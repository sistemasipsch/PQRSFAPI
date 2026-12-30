package co.clinicalhouse.pqrsf.correo;

import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Completa lo que el correo no dice con una etiqueta pero sí deja entender: quién es el paciente, la EPS, el régimen, la población
 * por la edad, la dirección dentro de una frase… Lo que se dedujo (no está escrito tal cual) queda en un aviso para que la jefe lo confirme.
 */
final class InterpretePqrsf {

    private InterpretePqrsf() {}

    private static final String[] CAMPOS = {"PrimerNombre", "SegundoNombre", "PrimerApellido", "SegundoApellido", "TipoDocumento", "NumeroDocumento",
            "Direccion", "Telefono"};

    /** EPS y entidades: nombre que se guarda y formas de escribirla (sin tildes). */
    private static final String[][] ENTIDADES = {
            {"Nueva EPS", "nueva ?eps|la nueva e\\.p\\.s"}, {"Sanitas", "(?:eps ?)?(?:col)?sanitas"}, {"EPS Sura", "(?:eps ?)?sura|epssura|suramericana"},
            {"Salud Total", "salud ?total"}, {"Coosalud", "coo?salud"}, {"Compensar", "compensar"}, {"Famisanar", "famisanar"},
            {"Mutual Ser", "mutual ?ser"}, {"Savia Salud", "savia ?salud"}, {"Emssanar", "ems?sanar"}, {"Asmet Salud", "asmet ?salud"},
            {"Cajacopi", "cajacopi"}, {"Capital Salud", "capital ?salud"}, {"Aliansalud", "aliansalud"}, {"Comfaoriente", "comfaoriente"},
            {"Comfenalco Valle", "comfenalco"}, {"SOS", "eps sos|servicio occidental de salud"}, {"Dusakawi", "dusakawi"}, {"Mallamas", "mallamas"},
            {"Pijaos Salud", "pijaos"}, {"Capresoca", "capresoca"}, {"Familiar de Colombia", "familiar de colombia"}, {"Ecoopsos", "ecoopsos"},
            {"FOMAG (Magisterio)", "fomag|magisterio|fiduprevisora"}, {"Policía Nacional", "sanidad (?:de la )?policia|policia nacional"},
            {"Sanidad Militar", "sanidad militar|fuerzas militares"}, {"Ecopetrol", "ecopetrol"}
    };

    private static final String[][] POBLACIONES = {
            {"Mujer gestante", "embarazad[ao]|en embarazo|gestante|semanas de gestacion"}, {"Víctimas", "victimas? (?:del conflicto|de la violencia)"},
            {"Desplazados", "desplazad[oa]s?(?! hasta| a )"}, {"Indígenas", "indigenas?"}, {"Afrodescendientes", "afro(?:descendiente|colombian[oa])s?"},
            {"Veterano de la fuerza pública", "veteran[oa] de (?:la )?(?:fuerza|guerra)"}, {"LGBTIQ+", "lgbti\\w*"},
            {"Movilidad reducida", "silla de ruedas|movilidad reducida|no (?:puede|puedo) caminar|postrad[oa]|encamad[oa]"},
            {"Usuario con debilidad manifiesta", "discapacidad|discapacitad[oa]|debilidad manifiesta"},
            {"Adulto Mayor", "adult[oa] mayor|tercera edad|ancian[oa]"}, {"Lactantes", "recien nacid[oa]|lactante"}
    };

    /** Habla de otra persona: «mi mamá», «la paciente», «mi hijo». */
    static final String PARIENTE = "mi (?:senora? |difunt[oa] |querid[oa] |segund[oa] )?(?:hij|mam|madre|pap|padre|espos|marido|mujer|abuel|herman|suegr|ti[oa]|sobrin|niet|cunad|yerno|nuera|bebe|"
            + "pareja|companer|nin[oa]|prim[oa]|familiar|pariente|amig|vecin)[a-z]*";
    private static final Pattern OTRA_PERSONA = Pattern.compile("(?<![a-z])(?:" + PARIENTE + "|(?:el|la|del|al|una?) (?:paciente|usuari[oa]|afiliad[oa]|senora?|nin[oa]|menor)"
            + "|en (?:representacion|nombre) de|acudiente|cuidador[a]? de|de ella)(?![a-z])");
    private static final String ES_EL_PACIENTE = "(?<![a-z])(?:soy (?:yo )?(?:el|la|un|una)|en calidad de|como) (?:mism[oa] )?(?:paciente|usuari[oa]|afiliad[oa]|afectad[oa])(?! de)(?![a-z])";
    private static final Pattern PRIMERA_PERSONA = Pattern.compile("(?<![a-z])(?:me|mi|mis|yo|soy|estoy|tengo|necesito|solicito|conmigo)(?![a-z])");

    private static final Pattern DIRECCION = Pattern.compile(
            "(?<![a-z])(?:calle|cll|cl|carrera|cra|kra|kr|cr|avenida|av|diagonal|diag|dg|transversal|transv|tv)\\.? ?\\d{1,3}(?:[a-z]{2}| ?[a-z])?(?: ?bis)?(?: (?:norte|sur|este|oeste))?"
                    + " ?(?:#|no\\.?|nro\\.?|n[°º.]|numero|con|-)? ?\\d{1,3} ?[a-z]?(?: ?(?:-|–) ?\\d{1,3})?(?![\\d/])"
                    + "(?:,? ?(?:(?:del? )?(?:barrio|br|urbanizacion|urb|conjunto|apartamento|apto|torre|casa|piso|interior|int|bloque|lote|manzana|mz)\\.? [a-z0-9]+(?: (?!(?:y|o|pero|que|aqui|aca|ahi|alla|donde|cerca|frente|al|por|para|su|se|es|tel|telefono|cel|celular|mi|en|con|de|desde|hace|apto|torre|casa|barrio|eps|a|me|no|la telefono)\\b)[a-z0-9]+){0,3}))*"
                    + "(?: de (?:la |los |las )?(?!nueva|la|los)[a-z]{4,})?"
                    + "|(?<![a-z])(?:manzana|mz)\\.? ?[a-z0-9]{1,3},? ?(?:casa|lote|cs)\\.? ?\\d{1,3}(?:,? barrio [a-z]+(?: (?!(?:y|o|pero|que|aqui|aca|ahi|alla|donde|cerca|frente|al|por|para|su|se|es|tel|telefono|cel|celular|mi|en|con|de|desde|eps|me|no)\\b)[a-z]+)?)?"
                    + "|(?<![a-z])(?:vereda|corregimiento) (?:de )?[a-z]+(?: [a-z]+)?");
    /** «…del barrio El Llano aquí en Cúcuta»: la ciudad que sigue a la dirección. */
    private static final Pattern CIUDAD = Pattern.compile("^[ ,]*(?:(?:aqui|aca) )?(?:(?:en|de) )?(?:la ciudad de )?(?:san jose de )?(cucuta|villa del rosario|los patios|el zulia|ocana|pamplona|tibu|chinacota|sardinata|puerto santander|"
            + "san cayetano|abrego|bucaramanga|floridablanca|bogota|medellin|cali|barranquilla|cartagena|valledupar|santa marta)(?![a-z])");
    /** De quién se habla: «de él», «de mi papá», «del paciente». */
    private static final String DE_PACIENTE = "(?:de (?:el|ella|(?:el|la) (?:paciente|senora?|nin[oa]|menor)|" + PARIENTE + "[a-z]*(?: [a-z]+){0,3})|del (?:paciente|senor|menor|nino|usuario|afiliado))";
    private static final Pattern QUIEN_VIVE = Pattern.compile("(?<![a-z])(?:((?:yo )?vivo|resido|mi direccion|mi casa|mi residencia|mi domicilio)|(vivimos|residimos|nuestra (?:casa|direccion|residencia))"
            + "|(viven?|residen?|su (?:direccion|casa|residencia|domicilio)|(?:direccion|casa|residencia|domicilio) " + DE_PACIENTE + "))(?![a-z])");
    private static final Pattern VIVEN_JUNTOS = Pattern.compile("(?<![a-z])(?<!no )(?:(?:con)?viven? conmigo|vivo con (?:el|ella)|vivimos (?:juntos|juntas|los dos|las dos|en la misma)"
            + "|(?:en|es|tenemos|con) (?:la |mi )?(?:misma|mism[ao] que la mia) (?:direccion|casa|residencia|vivienda)(?! (?:de correo|electronica))|(?:en |es )?(?:el |mi )mismo domicilio)(?![a-z])");
    private static final Pattern EDAD = Pattern.compile(
            "(?<![a-z])(?:(tengo|yo de)|tiene|de|con|edad(?: de)?|cumplio|,)[ :]*(\\d{1,3}) ?(anos|anitos|meses)(?! (?:con|de (?:tratamiento|servicio|afiliad|estar|espera)|esperando|afiliad|en))|edad ?[:=]? ?(\\d{1,3})(?!\\d)");
    private static final Pattern NACIMIENTO = Pattern.compile("(?:nacimiento|fecha nac|nacid[oa] el|nacio el)[ .:]*(\\d{1,2})[/ .-](?:de )?(\\d{1,2}|[a-z]{3,10})[/ .-](?:del? )?(\\d{4})");
    private static final List<String> MESES = List.of("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic");

    /** Completa {@code datos} y devuelve los avisos de lo que se dedujo. */
    static List<String> completar(Map<String, String> datos, String mensaje, List<String> cartas, String remitente, String nombreRemitente) {
        List<String> avisos = new ArrayList<>();
        String original = (mensaje + "\n" + String.join("\n", cartas)).replaceAll("[*_\\u200B]+", " ").replaceAll("\\s+", " ");
        String plano = Palabra.sinTildes(original);
        boolean institucion = esInstitucion(remitente, nombreRemitente);

        // 1. ¿Quién es quién?
        if (!institucion && !datos.containsKey("famPrimerNombre") && !datos.containsKey("famPrimerApellido")) {
            // «Oscar J»: una inicial no es un apellido
            FormularioPqrsf.partirNombre(nombreRemitente == null ? null : nombreRemitente.replaceAll("(?<=\\S)\\s+\\p{L}\\.?(?=\\s|$)", ""), "fam").forEach(datos::putIfAbsent);
        }
        // «Andrés» en el remitente y «Andrés Castro» al final del mensaje: es la misma persona, con su apellido
        if (datos.containsKey("famPrimerNombre") && !datos.containsKey("famPrimerApellido") && original.length() == plano.length()) {
            String solo = Palabra.sinTildes(datos.get("famPrimerNombre"));
            for (Matcher m = Pattern.compile("(?<![a-z])" + Pattern.quote(solo) + "(?![a-z])").matcher(plano); m.find(); ) {
                String completo = alComienzo(original.substring(m.start()), true);
                Map<String, String> partes = completo == null ? Map.of() : FormularioPqrsf.partirNombre(completo, "fam");
                if (!partes.containsKey("famPrimerApellido") || Palabra.clave(partes.get("famPrimerApellido")).equals(Palabra.clave(datos.get("pacPrimerApellido")))
                        && Palabra.clave(solo).equals(Palabra.clave(datos.get("pacPrimerNombre")))) continue;
                datos.putAll(partes);
                break;
            }
        }
        boolean conPaciente = datos.containsKey("pacPrimerNombre") || datos.containsKey("pacPrimerApellido");
        String sinEntidad = plano.replaceAll("la usuari[oa] y contrasena", "").replaceAll(ES_EL_PACIENTE, " ");
        boolean esElPaciente = sinEntidad.length() < plano.length() && Pattern.compile(ES_EL_PACIENTE).matcher(plano).find();
        boolean misma = false;
        // El remitente es «Pedro» y el único nombrado es «Pedro Nel Quintero»: es él mismo
        if (conPaciente && !datos.containsKey("famPrimerApellido") && !OTRA_PERSONA.matcher(sinEntidad).find() && !Palabra.clave(datos.get("famPrimerNombre")).isEmpty()
                && Palabra.clave(datos.get("famPrimerNombre")).equals(Palabra.clave(datos.get("pacPrimerNombre")))) {
            datos.keySet().removeIf(k -> k.matches("fam(?:Primer|Segundo)(?:Nombre|Apellido)"));
            misma = true;
        } else if (mismoNombre(datos)) {
            misma = true;
        } else if (!conPaciente && esElPaciente && datos.containsKey("famPrimerNombre")) {
            misma = true;
        } else if (!conPaciente && !institucion && datos.containsKey("famPrimerNombre")
                && !OTRA_PERSONA.matcher(sinEntidad).find() && PRIMERA_PERSONA.matcher(plano).find()) {
            misma = true;
            avisos.add("el paciente es quien escribe, porque no menciona a otra persona");
        } else if (conPaciente && institucion && !datos.containsKey("famPrimerNombre")) {
            misma = true;
            avisos.add("quien solicita es el mismo paciente, porque el correo lo envía una entidad");
        }

        if (!misma) documentoDeQuienEscribe(datos, original, plano);

        // 2. Dirección, edad y población
        if (direccion(datos, original, plano, misma)) avisos.add("la dirección se le puso al paciente, porque el correo no dice de quién es");
        // «Vive conmigo en la misma dirección»
        if (!misma && VIVEN_JUNTOS.matcher(plano).find() && datos.containsKey("famDireccion") != datos.containsKey("pacDireccion")) {
            boolean faltaPaciente = !datos.containsKey("pacDireccion");
            compartir(datos, "Direccion");
            avisos.add("la dirección " + (faltaPaciente ? "del paciente" : "de quien radica") + " es la misma, porque el correo dice que viven juntos");
        }
        correos(datos, plano, misma);
        Integer meses = edadEnMeses(plano, misma);
        if (!datos.containsKey("pacPoblacion")) {
            String poblacion = Arrays.stream(POBLACIONES).filter(p -> Pattern.compile("(?<![a-z])(?<!no es )(?:" + p[1] + ")(?![a-z])").matcher(plano).find())
                    .map(p -> p[0]).findFirst().orElse(null);
            if (poblacion == null && meses != null) {
                int anios = meses / 12;
                poblacion = anios >= 60 ? "Adulto Mayor" : anios >= 18 ? "Ninguno" : anios >= 12 ? "Adolescentes" : anios >= 2 ? "Niños(as)" : "Lactantes";
                avisos.add("la población (" + poblacion + ") se tomó por la edad: " + (anios > 0 ? anios + " años" : meses + " meses"));
            }
            FormularioPqrsf.ponerEn(datos, "pacPoblacion", poblacion);
        }

        // 3. EPS y régimen
        if (!datos.containsKey("pacEntidad")) {
            String eps = entidad(plano);
            String dominio = remitente == null || !remitente.contains("@") ? "" : remitente.substring(remitente.indexOf('@') + 1);
            if (eps == null && institucion && (eps = entidad((nombreRemitente == null ? "" : Palabra.sinTildes(nombreRemitente)) + " " + dominio.replaceAll("[.\\-]", " ")
                    .replaceAll("^eps", "eps "))) != null) avisos.add("la EPS se tomó de quien envía el correo");
            FormularioPqrsf.ponerEn(datos, "pacEntidad", eps);
        }
        if (!datos.containsKey("pacRegimen")) {
            boolean contributivo = plano.matches(".*(?<![a-z])(?:contributivo|cotizante)(?![a-z]).*");
            boolean subsidiado = plano.matches(".*(?<![a-z])(?:subsidiado|sisben)(?![a-z]).*");
            String regimen = contributivo != subsidiado ? (contributivo ? "Régimen Contributivo" : "Régimen Subsidiado") : null;
            if (regimen == null && !contributivo && datos.getOrDefault("pacEntidad", "").matches("FOMAG.*|Polic.*|Sanidad M.*|Ecopetrol")) regimen = "Especial";
            if (regimen == null && !contributivo && plano.matches(".*(?<![a-z])(?:paciente|usuari[oa]|atencion|servicio|forma) particular(?![a-z]).*")) regimen = "Particular";
            FormularioPqrsf.ponerEn(datos, "pacRegimen", regimen);
        }

        // «Nueva EPS - Subsidiado»: el régimen ya quedó en su campo
        datos.computeIfPresent("pacEntidad", (k, v) -> v.replaceFirst("(?i)^(?:r[eé]gimen )?(?:subsidiado|contributivo)\\s*[-–—/,:]+\\s*(?=\\S)", "").replaceFirst("(?i)(\\S)\\s*[-–(/,]\\s*(?:r[eé]gimen )?(?:subsidiado|contributivo)\\W*$", "$1"));

        // 4. El tipo de documento, si solo vino el número
        for (String q : List.of("pac", "fam")) {
            String numero = datos.get(q + "NumeroDocumento");
            if (numero == null || datos.containsKey(q + "TipoDocumento")) continue;
            if (meses != null && (q.equals("pac") || misma)) {
                int anios = meses / 12;
                String tipo = anios >= 18 ? "Cedula Ciudadanía" : anios >= 7 ? "Tarjeta de Identidad" : "Registro Civil";
                datos.put(q + "TipoDocumento", tipo);
                if (q.equals("pac")) avisos.add("el tipo de documento del paciente se tomó por la edad");
            }
        }

        // 5. La misma persona: lo que se sabe de una sirve para la otra
        if (misma) {
            for (String c : CAMPOS) {
                // El nombre se copia completo o no se copia: mezclar dos lecturas daría un nombre equivocado
                if (c.contains("Nombre") || c.contains("Apellido")) continue;
                compartir(datos, c);
            }
            for (String[] ab : new String[][]{{"fam", "pac"}, {"pac", "fam"}}) {
                if (datos.containsKey(ab[1] + "PrimerNombre") || datos.containsKey(ab[1] + "PrimerApellido")) continue;
                for (String c : CAMPOS) {
                    if ((c.contains("Nombre") || c.contains("Apellido")) && datos.containsKey(ab[0] + c)) datos.put(ab[1] + c, datos.get(ab[0] + c));
                }
            }
            if (!institucion && remitente != null && remitente.contains("@")) datos.putIfAbsent("pacEmail", remitente);
        }

        // Escritos en minúsculas: «matias gomez» → «Matias Gomez»
        datos.replaceAll((k, v) -> k.matches("(?:fam|pac)(?:Primer|Segundo)(?:Nombre|Apellido)") && v.equals(v.toLowerCase())
                ? Pattern.compile("(?<!\\p{L})\\p{L}(?=\\p{L})").matcher(v).replaceAll(x -> x.group().toUpperCase()).replaceAll("(?i)^(de|del) ", "$1 ") : v);

        // 6. El relato
        if (!datos.containsKey("descripcionPeticion")) {
            for (String carta : cartas) {
                String relato = FormularioPqrsf.relato(carta);
                if (relato != null) {
                    datos.put("descripcionPeticion", relato);
                    break;
                }
            }
        }
        return avisos;
    }

    /** «Hilda Rangel CC 109…», y quien envía el correo es Hilda Rangel: ese documento es suyo y no del paciente. */
    private static void documentoDeQuienEscribe(Map<String, String> datos, String original, String plano) {
        String nombre = Palabra.sinTildes(datos.get("famPrimerNombre"));
        String apellido = Palabra.sinTildes(datos.get("famPrimerApellido"));
        if (nombre.isEmpty() || apellido.isEmpty() || datos.containsKey("famNumeroDocumento")) return;
        for (Matcher d = FormularioPqrsf.DOCUMENTO_LIBRE.matcher(plano); d.find(); ) {
            if (!plano.substring(0, d.start()).matches(".*(?<![a-z])" + Pattern.quote(nombre) + "(?: [a-z]+){0,2} " + Pattern.quote(apellido) + "(?: [a-z]+)?[ ,.(\\-]*(?:identificad[oa] )?(?:con )?(?:la |el )?$")) continue;
            String numero = FormularioPqrsf.documento(d.group(2));
            if (numero == null) continue;
            datos.put("famNumeroDocumento", numero);
            FormularioPqrsf.ponerEn(datos, "famTipoDocumento", FormularioPqrsf.tipoDe(d.group(1)));
            if (numero.equals(datos.get("pacNumeroDocumento"))) {
                datos.remove("pacNumeroDocumento");
                datos.remove("pacTipoDocumento");
            }
            return;
        }
    }

    private static void compartir(Map<String, String> datos, String campo) {
        String a = datos.get("fam" + campo);
        String b = datos.get("pac" + campo);
        // Un tipo de documento solo vale para su propio número
        if (campo.equals("TipoDocumento") && datos.containsKey("famNumeroDocumento") && datos.containsKey("pacNumeroDocumento")
                && !datos.get("famNumeroDocumento").equals(datos.get("pacNumeroDocumento"))) return;
        if (a == null && b != null) datos.put("fam" + campo, b);
        if (b == null && a != null) datos.put("pac" + campo, a);
    }

    private static boolean mismoNombre(Map<String, String> d) {
        for (String c : List.of("PrimerNombre", "PrimerApellido")) {
            String a = Palabra.clave(d.get("fam" + c));
            if (a.isEmpty() || !a.equals(Palabra.clave(d.get("pac" + c)))) return false;
        }
        String a = Palabra.clave(d.get("famSegundoApellido"));
        String b = Palabra.clave(d.get("pacSegundoApellido"));
        String na = d.get("famNumeroDocumento");
        String nb = d.get("pacNumeroDocumento");
        return (a.isEmpty() || b.isEmpty() || a.equals(b)) && (na == null || nb == null || na.equals(nb));
    }

    /** Una EPS, una superintendencia o un área: no es la persona que se queja. */
    static boolean esInstitucion(String remitente, String nombre) {
        String n = " " + Palabra.sinTildes(nombre).replaceAll("[^a-z0-9]+", " ") + " ";
        String c = remitente == null ? "" : remitente.toLowerCase();
        return n.matches(".* (?:eps|ips|sas|pqrs?f?d?|superintendencia|supersalud|secretaria|personeria|defensoria|alcaldia|gobernacion|atencion|servicio|usuarios?|notificaciones|juzgado|hospital|clinica|siau|calidad) .*")
                || entidad(n) != null
                || c.matches(".*@(?:.*\\.)?(?:eps|supersalud|sanitas|nuevaeps|epssura|coosalud|saludtotal|famisanar|compensar)[a-z]*\\..*|.*\\.gov\\.co")
                || c.matches("(?:pqrs?|siau|atencion|servicio|notificacion|radicacion)[a-z.\\-_]*@.*");
    }

    /** Primera EPS conocida que nombra un texto sin tildes; null si ninguna. */
    static String entidad(String plano) {
        String mejor = null;
        int primera = Integer.MAX_VALUE;
        for (String[] e : ENTIDADES) {
            Matcher m = Pattern.compile("(?<![a-z@.])(?:" + e[1] + ")(?![a-z])").matcher(plano);
            if (m.find() && m.start() < primera) {
                primera = m.start();
                mejor = e[0];
            }
        }
        return mejor;
    }

    /** «mi correo es…» es el de quien escribe, para responderle; «el correo de él es…», el del paciente. */
    private static void correos(Map<String, String> datos, String plano, boolean misma) {
        for (Matcher m = Pattern.compile("[a-z0-9._%+\\-]+@[a-z0-9\\-]+(?:\\.[a-z0-9\\-]+)+").matcher(plano); m.find(); ) {
            String antes = plano.substring(Math.max(0, m.start() - 70), m.start());
            String rotulo = "(?:correo|e-?mail)(?: electronico)?(?: personal)?";
            String fin = "(?: (?:es|al|a|para|respuesta|responderme|contactarme))*[ :,]*$";
            if (antes.matches(".*(?<![a-z])(?:su " + rotulo + "|" + rotulo + " " + DE_PACIENTE + ")" + fin)) FormularioPqrsf.ponerEn(datos, "pacEmail", m.group());
            else if (antes.matches(".*(?<![a-z])mi " + rotulo + fin)) FormularioPqrsf.ponerEn(datos, misma ? "pacEmail" : "respCorreo", m.group());
        }
    }

    /** ¿El teléfono que sigue a este texto es del paciente? «su celular es», «el teléfono de él es», «a mi papá lo llaman al». */
    static boolean telefonoDelPaciente(String antes) {
        String numero = "(?:numero|telefono|tel|cel|celular|contacto|whatsapp)";
        return antes.matches(".*(?<![a-z])(?:su " + numero + "(?: de \\w+)*|" + numero + "(?: de (?:contacto|telefono|celular))? " + DE_PACIENTE
                + "|(?:contactarl[oa]|llamarl[oa]|ubicarl[oa]|localizarl[oa]|(?:hablar|comunicarse) con (?:el|ella))(?: a (?:el|ella))?(?: directo| directamente)?)(?: (?:es|al|en|por)(?: el)?(?: " + numero + ")?)*[ :.,]*(?:\\+?57 ?)?$");
    }

    /** Devuelve true si la dirección se le puso al paciente sin que el texto diga de quién es. */
    private static boolean direccion(Map<String, String> datos, String original, String plano, boolean misma) {
        if (original.length() != plano.length()) original = plano;
        Matcher m = DIRECCION.matcher(plano);
        String suelta = null;
        while (m.find()) {
            String antes = plano.substring(Math.max(0, m.start() - 45), m.start());
            // La dirección de la clínica no es la de la persona
            if (antes.matches(".*(?<![a-z])(?:sede|ips|clinica|consultorio|oficina|punto)(?![a-z]).*")) continue;
            String valor = original.substring(m.start(), m.end()).replaceAll("[\\s,]+$", "");
            // Si esa misma dirección ya se leyó de una casilla, no se repite
            if (datos.values().stream().anyMatch(v -> v.contains(valor))) continue;
            // «Vivo en… y él vive en…»: manda lo último que se dijo antes de la dirección
            int dueno = 0;
            for (Matcher q = QUIEN_VIVE.matcher(antes); q.find(); ) dueno = q.group(1) != null ? 1 : q.group(2) != null ? 2 : 3;
            boolean deQuienEscribe = dueno == 1;
            boolean deAmbos = dueno == 2;
            boolean dePaciente = dueno == 3 || dueno == 0 && antes.matches(".*(?<![a-z])(?:residente|domiciliad[oa]|ubicad[oa]|direccion|domicilio)(?![a-z]).*");
            Matcher ciudad = CIUDAD.matcher(plano.substring(m.end()));
            String completa = ciudad.find() ? valor + ", " + original.substring(m.end() + ciudad.start(1), m.end() + ciudad.end(1)) : valor;
            if (deQuienEscribe || deAmbos) FormularioPqrsf.ponerEn(datos, "famDireccion", completa);
            if (dePaciente && !deQuienEscribe || deAmbos) FormularioPqrsf.ponerEn(datos, "pacDireccion", completa);
            if (deQuienEscribe || deAmbos || dePaciente) continue;
            if (misma) FormularioPqrsf.ponerEn(datos, "pacDireccion", completa);
            else if (suelta == null) suelta = completa;
        }
        if (suelta == null || datos.containsKey("pacDireccion") || datos.containsKey("famDireccion")) return false;
        datos.put("pacDireccion", suelta);
        return true;
    }

    /** Edad del paciente en meses; null si no se dice (o si es la de quien escribe por otra persona). */
    private static Integer edadEnMeses(String plano, boolean misma) {
        Matcher n = NACIMIENTO.matcher(plano);
        if (n.find()) {
            String mes = n.group(2);
            int numero = mes.matches("\\d+") ? Integer.parseInt(mes) : MESES.indexOf(mes.substring(0, 3)) + 1;
            try {
                Period p = Period.between(LocalDate.of(Integer.parseInt(n.group(3)), numero, Integer.parseInt(n.group(1))), LocalDate.now());
                if (!p.isNegative() && p.getYears() < 120) return (int) p.toTotalMonths();
            } catch (java.time.DateTimeException e) {
                // Fecha mal escrita: se busca la edad
            }
        }
        for (Matcher m = EDAD.matcher(plano); m.find(); ) {
            if (m.group(1) != null && !misma) continue;
            String antes = plano.substring(Math.max(0, m.start() - 12), m.start());
            if (antes.matches(".*(?:hace|mas|menos|cerca|desde|durante|llev\\w+)\\s*$")) continue;
            int valor = Integer.parseInt(m.group(2) != null ? m.group(2) : m.group(4));
            boolean enMeses = "meses".equals(m.group(3));
            // «de 3 meses» puede ser una espera: solo cuenta si se dice «tiene» o «edad»
            if (enMeses && !m.group().matches("(?:tiene|edad).*") && !antes.matches(".*(?:bebe|hij[oa]|nin[oa]|niet[oa]) *$")) continue;
            if (valor > 0 && valor < 115) return enMeses ? valor : valor * 12;
        }
        return null;
    }

    // ------------------------------------------------------------------ Nombres

    /** Nombres de pila comunes (sin los que también son apellidos frecuentes). Sirven para saber dónde terminan los nombres. */
    private static final Set<String> NOMBRES = Arrays.stream(("maria jose luis carlos juan ana luz jorge pedro marta martha rosa carmen gloria blanca nubia flor alba olga "
            + "teresa isabel elena patricia claudia sandra monica paola andrea diana laura natalia carolina camila valentina daniela alejandra alejandro andres felipe "
            + "sebastian david daniel miguel angel antonio manuel jesus francisco javier fernando hernando eduardo ricardo roberto alberto jaime alvaro gustavo cesar oscar "
            + "victor hugo edgar edgardo henry william wilson jhon john jhonatan jonathan kevin brayan bryan cristian christian diego ivan mauricio rafael ramon raul ruben "
            + "sergio julio julian enrique ernesto emilio guillermo gabriel gabriela nelson orlando pablo samuel santiago mateo nicolas esteban leonardo fabian fabio "
            + "yolanda beatriz cecilia esperanza stella estella amparo consuelo mercedes margarita ines lucia lucila juana juliana sara sofia mariana isabella salome luciana "
            + "ashly nicole karen katherine catalina viviana liliana adriana angela angelica yenny jenny yesenia leidy lady erika ingrid johana johanna milena marcela "
            + "marina mary dary myriam miriam nelly nancy doris edith elsa elvira emma ester esther fanny gladys graciela helena hilda irma josefa josefina leonor ligia "
            + "lilia lina luisa magdalena maritza matilde ofelia omaira pilar ramiro reinaldo rodrigo rosalba ruth silvia sonia susana tatiana trinidad vanessa veronica "
            + "wilmer yamile yaneth zoraida zulay belen socorro rocio fernanda lorena paula dora alicia alfonso alfredo armando arturo carlota constanza cristina domingo "
            + "eliana elizabeth eugenia ezequiel humberto ignacio jairo joaquin joel karina lucas marcos marco mario matias maximiliano omar rebeca tomas ximena gerardo german yuli yulieth yulia xiomara hilda edgar emiliano milena teresa oscar aura ayda aida amanda ana argemiro aurelio benjamin bernardo bertha betty camilo carmenza "
            + "celia celina clara clemencia custodia danna dayana deisy delia dilia edilma eduvina efrain eliecer elias elkin elvia emely emiliana enith esperanza evelyn felix "
            + "flora florentino fredy freddy geraldine gilma giovanny gladis gonzalo gregorio hermes herminda hernan ines iris isaac isidro ivon jacinto jairo jefferson jennifer jeronimo jessica "
            + "jimmy karol katerin kelly lady laureano leidi leonilde lisbeth lizeth luzmila magaly maira manuela marlene marleny marlon martina mayra mercy mery miguelina "
            + "nel ciro alirio edilia valery valeri emerson duvan danilo heriberto hermelinda ismenia jesusa leandro lizbeth miller moises nataly nohora nohemi noemi norma norberto nury olinda oliva olivia paulina ramona raquel rosmira rubiela sebastiana shirley smith stefania stephanie "
            + "stiven thiago transito vicente virginia viviana wendy yadira yamid yeison yesid yolima yudy yurley zaida "
            + "dario alexander alexis ariel adolfo agustin amelia antonia arley catherine deiby dilan euclides evaristo griselda hortensia jacqueline jenifer josue leyla libia "
            + "lorenzo marisol nidia orfa ronald rosaura rosmary saray sindy ubaldo ulises wilfredo yamileth yaritza yajaira yorgelis "
            + "gilberto hector hernan ismael leonel libardo octavio rigoberto rogelio rosario saul simona valeria ximena yuliana").split(" "))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /** Palabras donde termina un nombre escrito dentro de una frase. */
    private static final Set<String> PARAR = Arrays.stream(("que quien con sin por para en al a y o e se su sus es era fue ha han he me mi le les lo no si ya un una el tiene tengo esta estaba estan "
            + "estoy lleva llevo llego vive vivo reside necesita necesito requiere requiero solicita solicito solicitamos pide pido presenta presento presentar refiere manifiesta indica informa expresa dice "
            + "padece sufre salio murio cayo desde hace hasta cuando donde como porque pues muy mas identificada identificado identificacion cedula documento cc ti ce rc nit ppt pep nuip "
            + "afiliada afiliado usuaria usuario paciente afectada afectado mayor menor adulto adulta anos edad telefono tel celular cel correo email eps ips direccion residente domiciliada "
            + "domiciliado beneficiaria beneficiario cotizante quiero quisiera queria escribo soy sala comun nombre nombres apellido apellidos datos registrada registrado plan firma area responsable "
            + "cama atencion queja reclamo peticion solicitud terapia cita medicamento radicado madre padre hija hijo esposa esposo acudiente familiar cuidadora desea dado dada recibe recibio "
            + "coordinador coordinadora auxiliar gestor gestora jefe analista asesor asesora atentamente cordialmente gracias ante sobre "
            + "toda todo todos ella ellos nadie nunca siempre pertenece pertenezco numero diagnostico diagnosticada diagnosticado hospitalizada hospitalizado esperando").split(" "))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /** «MI HIJA VALERY LEAL» → «VALERY LEAL»: en mayúsculas, un nombre arrastra las palabras de antes. */
    static String sinComienzo(String nombre) {
        String[] p = nombre.trim().split("\\s+");
        int desde = 0;
        for (int i = 0; i < p.length; i++) {
            String c = Palabra.clave(p[i]);
            // «Rosalba Niño de Parra»: después de un nombre de pila, Niño es el apellido
            if (c.equals("nino") && i > 0 && NOMBRES.contains(Palabra.clave(p[i - 1]))) continue;
            if (PARAR.contains(c) || c.matches("(?:mam|pap)(?:a|i|ita|ito)|abuel(?:it)?[oa]|herman(?:it)?[oa]|senora?|suegr[oa]|ti[oa]|niet(?:ec?it)?[oa]|nin[oa]|bebe")) desde = i + 1;
        }
        return p.length - desde < 2 ? null : String.join(" ", Arrays.copyOfRange(p, desde, p.length));
    }

    static boolean esNombreComun(String palabra) {
        return NOMBRES.contains(Palabra.clave(palabra));
    }

    /**
     * Nombre con el que empieza un texto, hasta donde deja de serlo; null si no empieza con uno. Escrito en minúsculas solo se
     * acepta si la primera palabra es un nombre de pila conocido: «mi mamá rosa lima» sí, «mi mamá no pudo» no.
     */
    static String alComienzo(String texto) {
        return alComienzo(texto, false);
    }

    /** @param seguro si lo que sigue tiene que ser un nombre, aunque no sea de los conocidos */
    static String alComienzo(String texto, boolean seguro) {
        List<String> nombre = new ArrayList<>();
        List<String> enlaces = new ArrayList<>();
        boolean minusculas = false;
        String[] palabrasTexto = texto.trim().split("\\s+", 8);
        // «mi esposa keidy tatiana solano»: el primero no es conocido, pero el segundo sí
        if (palabrasTexto.length > 1 && !PARAR.contains(Palabra.clave(palabrasTexto[0])) && palabrasTexto[0].matches("\\p{L}{3,}") && esNombreComun(palabrasTexto[1])) seguro = true;
        for (String original : palabrasTexto) {
            String t = original.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "");
            String clave = Palabra.clave(t);
            if (clave.isEmpty() || original.matches("^[(\\-–:].*") || t.matches(".*\\d.*")) break;
            if (clave.matches("de|del|la|las|los")) {
                // En minúsculas, «jose gomez de sanitas» no es un apellido: solo se acepta «de la», «de los», «del»
                if (nombre.isEmpty() || minusculas && !enlaces.isEmpty() && enlaces.size() > 2) break;
                enlaces.add(t);
                continue;
            }
            if (minusculas && enlaces.size() == 1 && enlaces.get(0).equals("de") || !enlaces.isEmpty() && entidad(clave) != null) break;
            if (PARAR.contains(clave) || clave.length() < 2 || !t.matches("[\\p{L}\\p{M}'\\-]+")) break;
            if (nombre.isEmpty()) {
                minusculas = Character.isLowerCase(t.charAt(0));
                if (minusculas && !seguro && !NOMBRES.contains(clave)) break;
            } else if (!minusculas && Character.isLowerCase(t.charAt(0))) break;
            nombre.addAll(enlaces);
            enlaces.clear();
            nombre.add(t);
            // «rosa lima diaz murió…»: en minúsculas no hay forma de saber dónde termina; nombre y dos apellidos, o cuatro si el segundo también es nombre
            long palabras = nombre.stream().filter(x -> !x.matches("(?i)de|del|la|las|los")).count();
            boolean dosNombres = palabras > 1 && NOMBRES.contains(Palabra.clave(nombre.get(1)));
            if (palabras >= (minusculas && !dosNombres ? 3 : 4) || original.matches(".*[,.;:)]$")) break;
        }
        return nombre.isEmpty() ? null : String.join(" ", nombre);
    }
}
