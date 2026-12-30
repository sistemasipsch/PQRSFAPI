package co.clinicalhouse.pqrsf.correo;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Una palabra de un documento y el lugar que ocupa en la hoja (en puntos; {@code y} es el centro del renglón).
 * {@code celda} identifica la celda de la tabla de Word; -1 si el documento no la indica (PDF, texto).
 */
record Palabra(String texto, double x0, double x1, double y, double alto, int celda) {

    /** «Cédula» → «cedula», «T.D» → «td», «N°» → «n»: solo letras sin tilde y números. */
    String clave() {
        return clave(texto);
    }

    static String clave(String texto) {
        return sinTildes(texto).replaceAll("[^a-z0-9]", "");
    }

    /** Minúsculas y sin tildes, conservando espacios y puntuación. */
    static String sinTildes(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    double centro() {
        return (x0 + x1) / 2;
    }
}
