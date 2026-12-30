package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Nombre de una persona natural separado en sus partes (mismo orden que el formulario PQRSF).
 * Se incrusta en las entidades con @AttributeOverrides para darle a cada columna su prefijo.
 */
@Embeddable
public class NombrePersona {

    /**
     * Letras (con tildes y ñ), espacios, apóstrofo, punto y guion; hasta 45 caracteres por parte,
     * para que el nombre completo (4 partes) quepa en las columnas de 200 caracteres ya existentes.
     */
    private static final Pattern VALIDO = Pattern.compile("^[\\p{L}][\\p{L} '.-]{0,44}$");

    @Column(length = 60)
    private String primerApellido;

    @Column(length = 60)
    private String segundoApellido;

    @Column(length = 60)
    private String primerNombre;

    @Column(length = 60)
    private String segundoNombre;

    protected NombrePersona() {
    }

    private NombrePersona(String primerApellido, String segundoApellido, String primerNombre, String segundoNombre) {
        this.primerApellido = primerApellido;
        this.segundoApellido = segundoApellido;
        this.primerNombre = primerNombre;
        this.segundoNombre = segundoNombre;
    }

    /**
     * Valida y normaliza las partes del nombre (primer apellido, segundo apellido y primer nombre obligatorios).
     *
     * @param de a quién pertenece el nombre, para los mensajes de error (p. ej. "del paciente")
     */
    public static NombrePersona de(String primerApellido, String segundoApellido, String primerNombre, String segundoNombre, String de) {
        return new NombrePersona(
                parte(primerApellido, "el primer apellido " + de, true),
                parte(segundoApellido, "el segundo apellido " + de, true),
                parte(primerNombre, "el primer nombre " + de, true),
                parte(segundoNombre, "el segundo nombre " + de, false));
    }

    /** true si se diligenció alguna parte (para secciones opcionales). */
    public static boolean alguno(String... partes) {
        return Stream.of(partes).anyMatch(p -> p != null && !p.isBlank());
    }

    private static String parte(String valor, String campo, boolean obligatorio) {
        String v = valor == null ? "" : valor.trim().replaceAll("\\s+", " ");
        if (v.isEmpty()) {
            if (obligatorio) throw new IllegalArgumentException("Ingrese " + campo + ".");
            return null;
        }
        if (!VALIDO.matcher(v).matches()) {
            throw new IllegalArgumentException("Revise " + campo + ": solo se permiten letras (máximo 45).");
        }
        return capitalizar(v);
    }

    /** Primera letra de cada palabra. */
    private static final Pattern INICIAL = Pattern.compile("(?<![\\p{L}\\p{M}])\\p{L}");

    /** «ASHLY nicole» → «Ashly Nicole», sin espacios sobrantes (null se conserva). Igual que en el formulario. */
    public static String capitalizar(String nombre) {
        if (nombre == null) return null;
        if (nombre.trim().equalsIgnoreCase(Pqrsf.NO_INFORMADO)) return Pqrsf.NO_INFORMADO; // no es un nombre
        String minusculas = nombre.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        return INICIAL.matcher(minusculas).replaceAll(m -> m.group().toUpperCase(Locale.ROOT));
    }

    /** "Primer Segundo nombre Primer Segundo apellido". */
    public String completo() {
        return Stream.of(primerNombre, segundoNombre, primerApellido, segundoApellido)
                .filter(p -> p != null && !p.isBlank())
                .collect(Collectors.joining(" "));
    }

    public String getPrimerApellido() { return primerApellido; }
    public String getSegundoApellido() { return segundoApellido; }
    public String getPrimerNombre() { return primerNombre; }
    public String getSegundoNombre() { return segundoNombre; }
}
