package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.NombrePersona;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Datos que un funcionario puede corregir en una PQRSF recibida por correo, antes o después de radicarla, y sus reglas. */
public final class DatosCorreo {

    /** Cómo se obtuvieron los datos («Llamada con el hijo el 28/12»): va en la misma petición, pero no es un campo del formulario. */
    public static final String COMUNICACION = "comunicacion";
    private static final int LARGO_COMUNICACION = 500;
    private static final List<String> TIPOS = List.of("(P) Petición", "(Q) Queja", "(R) Reclamo", "(S) Sugerencia", "(F) Felicitación", "(T) Tutela");

    private record Dato(String nombre, int largo, boolean obligatorio) {}

    private static final Map<String, Dato> PERSONAS = new LinkedHashMap<>();
    private static final Map<String, Dato> SOLICITUD = new LinkedHashMap<>();

    static {
        for (String[] q : new String[][]{{"fam", "del familiar"}, {"pac", "del paciente"}}) {
            PERSONAS.put(q[0] + "PrimerNombre", new Dato("Primer nombre " + q[1], 80, true));
            PERSONAS.put(q[0] + "SegundoNombre", new Dato("Segundo nombre " + q[1], 80, false));
            PERSONAS.put(q[0] + "PrimerApellido", new Dato("Primer apellido " + q[1], 80, true));
            PERSONAS.put(q[0] + "SegundoApellido", new Dato("Segundo apellido " + q[1], 80, false));
            PERSONAS.put(q[0] + "TipoDocumento", new Dato("Tipo de documento " + q[1], 50, true));
            PERSONAS.put(q[0] + "NumeroDocumento", new Dato("Número de documento " + q[1], 15, false));
            PERSONAS.put(q[0] + "Direccion", new Dato("Dirección " + q[1], 200, true));
            PERSONAS.put(q[0] + "Telefono", new Dato("Teléfono " + q[1], 30, true));
        }
        PERSONAS.put("pacEmail", new Dato("Correo del paciente", 150, false));
        PERSONAS.put("pacRegimen", new Dato("Régimen", 50, true));
        PERSONAS.put("pacEntidad", new Dato("EPS o entidad", 120, true));
        PERSONAS.put("pacPoblacion", new Dato("Tipo de población", 50, true));
        PERSONAS.put("respCorreo", new Dato("Correo para responder", 150, false));
        PERSONAS.put("enteControl", new Dato("Ente de control", 150, false));
        SOLICITUD.put("tipoPeticion", new Dato("Tipo de solicitud", 80, true));
        SOLICITUD.put("descripcionPeticion", new Dato("Descripción", 20000, true));
        SOLICITUD.put("medioRespuesta", new Dato("Forma de recibir la respuesta", 1, true));
        SOLICITUD.put("respDireccion", new Dato("Dirección para la respuesta", 200, false));
        SOLICITUD.put("respBarrio", new Dato("Barrio para la respuesta", 100, false));
        SOLICITUD.put("respMunicipio", new Dato("Municipio para la respuesta", 100, false));
        SOLICITUD.put("respTelefono", new Dato("Teléfono fijo para la respuesta", 30, false));
        SOLICITUD.put("respCelular", new Dato("Celular para la respuesta", 30, false));
        SOLICITUD.put("observaciones", new Dato("Observaciones", 2000, false));
    }

    private DatosCorreo() {}

    public static String nombre(String campo) {
        return (PERSONAS.containsKey(campo) ? PERSONAS : SOLICITUD).get(campo).nombre();
    }

    /** Los campos que se pueden cambiar, revisados y con su formato; los demás se ignoran. {@code sinRadicar}: también el tipo y la descripción. */
    public static Map<String, String> revisar(Map<String, String> datos, boolean sinRadicar) {
        Map<String, String> listos = new LinkedHashMap<>();
        PERSONAS.forEach((campo, dato) -> { if (datos.containsKey(campo)) listos.put(campo, valor(campo, dato, datos.get(campo))); });
        if (sinRadicar) SOLICITUD.forEach((campo, dato) -> { if (datos.containsKey(campo)) listos.put(campo, valor(campo, dato, datos.get(campo))); });
        return listos;
    }

    /** Lo que se escribió sobre la comunicación con el paciente; vacío si nada. */
    public static String comunicacion(Map<String, String> datos) {
        String v = datos.get(COMUNICACION) == null ? "" : datos.get(COMUNICACION).trim();
        if (v.length() > LARGO_COMUNICACION) throw new IllegalArgumentException("Comunicación con el paciente: es demasiado larga.");
        return v;
    }

    private static String valor(String campo, Dato dato, String escrito) {
        String v = escrito == null ? "" : escrito.trim();
        // «No informado» se puede dejar igual: se completa lo que ya se sepa
        if (v.equalsIgnoreCase(Pqrsf.NO_INFORMADO) && !SOLICITUD.containsKey(campo)) return dato.obligatorio() || campo.endsWith("NumeroDocumento") ? Pqrsf.NO_INFORMADO : "";
        if (campo.matches(".*(Nombre|Apellido)")) v = NombrePersona.capitalizar(v);
        if (campo.endsWith("NumeroDocumento")) v = v.replaceAll("[\\s.,]", "");
        if (campo.matches(".*(Telefono|Celular)")) {
            // «310 999 4455» y «310-999-4455» son el mismo número
            String digitos = v.replaceAll("[\\s.()-]", "").replaceFirst("^\\+57", "");
            // El fijo para la respuesta se guarda sin indicativo, como en el formulario
            if (digitos.matches("\\d{10}")) v = campo.equals("respTelefono") ? digitos : "+57 " + digitos;
        }
        if (campo.matches(".*(Email|Correo)")) v = v.toLowerCase();
        if (v.isEmpty()) {
            if (dato.obligatorio()) throw new IllegalArgumentException(dato.nombre() + ": este dato es obligatorio.");
            return v;
        }
        if (v.length() > dato.largo()) throw new IllegalArgumentException(dato.nombre() + ": es demasiado largo.");
        if (campo.endsWith("NumeroDocumento") && !v.matches("[0-9]{3,15}")) {
            throw new IllegalArgumentException(dato.nombre() + ": solo números, entre 3 y 15 dígitos.");
        }
        if (campo.equals("respTelefono") && !v.matches("60[0-9]{8}")) {
            throw new IllegalArgumentException(dato.nombre() + ": debe tener 10 números y empezar por 60.");
        }
        if (campo.equals("respCelular") && !v.matches("\\+57 3[0-9]{9}|\\+(?!57 )[0-9]{1,4} [0-9]{7,15}")) {
            throw new IllegalArgumentException(dato.nombre() + ": debe tener 10 números y empezar por 3.");
        }
        if (campo.equals("medioRespuesta") && !v.matches("[ABC]")) throw new IllegalArgumentException(dato.nombre() + ": elija A, B o C.");
        if (campo.matches("(fam|pac)Telefono") && !v.matches("(\\+57 )(3[0-9]{9}|60[0-9]{8})|\\+(?!57 )[0-9]{1,4} [0-9]{7,15}")) {
            throw new IllegalArgumentException(dato.nombre() + ": debe tener 10 números y empezar por 3 o por 60.");
        }
        if (campo.matches(".*(Email|Correo)") && !v.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            throw new IllegalArgumentException(dato.nombre() + ": no es un correo válido.");
        }
        if (campo.equals("tipoPeticion") && !TIPOS.contains(v)) throw new IllegalArgumentException(dato.nombre() + ": no es válido.");
        return v;
    }
}
