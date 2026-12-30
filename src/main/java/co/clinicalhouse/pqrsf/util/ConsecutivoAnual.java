package co.clinicalhouse.pqrsf.util;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Consecutivos anuales de los formularios: PREFIJO-AAAA-00001.
 * <p>
 * El año se toma SIEMPRE en hora de Colombia (America/Bogota), sin importar la zona del servidor:
 * 31/12/2026 11:59 p. m. → CH-REI-2026-00005; 01/01/2027 12:00 a. m. → CH-REI-2027-00001.
 * La numeración del año nuevo arranca en 00001 porque se busca el mayor consecutivo
 * que tenga el prefijo DEL AÑO EN CURSO (los del año anterior no cuentan).
 */
public final class ConsecutivoAnual {

    public static final ZoneId ZONA_COLOMBIA = ZoneId.of("America/Bogota");

    private ConsecutivoAnual() {}

    /** Año actual en Colombia. */
    public static int anioActual(Clock reloj) {
        return LocalDate.now(reloj.withZone(ZONA_COLOMBIA)).getYear();
    }

    /** "CH-REI" + 2027 → "CH-REI-2027-". */
    public static String prefijoDelAnio(String base, int anio) {
        return base + "-" + anio + "-";
    }

    /**
     * Con qué se buscan los consecutivos de un año. Lo normal es el prefijo ("CH-REI-2027-"); si el año va al final, un patrón con %
     * donde va el número ("TUT-CH-%-27").
     */
    public static String clave(String base, int anio, boolean anioAlFinal) {
        return anioAlFinal ? base + "-%-" + String.format("%02d", anio % 100) : prefijoDelAnio(base, anio);
    }

    /** El número de un consecutivo: el último grupo, o el penúltimo si el año va al final. */
    public static int numeroDe(String consecutivo, boolean anioAlFinal) {
        String[] grupos = consecutivo.split("-");
        return Integer.parseInt(grupos[grupos.length - (anioAlFinal ? 2 : 1)]);
    }

    /**
     * Siguiente consecutivo del año.
     *
     * @param base           prefijo sin año, p. ej. "CH-REI"
     * @param anio           año en curso (en Colombia)
     * @param mayorDelAnio   función que, dado el prefijo del año ("CH-REI-2027-"), devuelve el mayor consecutivo guardado con él
     * @param yaExiste       salvaguarda ante colisiones (datos editados a mano)
     */
    public static String siguiente(String base, int anio, Function<String, Optional<String>> mayorDelAnio,
                                   Predicate<String> yaExiste) {
        return siguiente(base, anio, 1, mayorDelAnio, yaExiste);
    }

    /** @param minimo menor número que puede salir (Configuración → Consecutivos) */
    public static String siguiente(String base, int anio, int minimo, Function<String, Optional<String>> mayorDelAnio,
                                   Predicate<String> yaExiste) {
        return siguiente(base, anio, minimo, 5, mayorDelAnio, yaExiste);
    }

    /** @param cifras con cuántas sale el número: 5 = 00001. Al pasarse sigue con una más. */
    public static String siguiente(String base, int anio, int minimo, int cifras, Function<String, Optional<String>> mayorDelAnio,
                                   Predicate<String> yaExiste) {
        return siguiente(base, anio, minimo, cifras, false, mayorDelAnio, yaExiste);
    }

    /** @param anioAlFinal TUT-CH-00001-27 en lugar de TUT-CH-2027-00001 (ver {@link #clave}) */
    public static String siguiente(String base, int anio, int minimo, int cifras, boolean anioAlFinal,
                                   Function<String, Optional<String>> mayorDelAnio, Predicate<String> yaExiste) {
        String clave = clave(base, anio, anioAlFinal);
        String antes = anioAlFinal ? clave.substring(0, clave.indexOf('%')) : clave;
        String despues = anioAlFinal ? clave.substring(clave.indexOf('%') + 1) : "";
        int siguiente = mayorDelAnio.apply(clave)
                .map(String::toUpperCase)
                .filter(c -> c.startsWith(antes) && c.endsWith(despues))
                .map(c -> {
                    try {
                        return Integer.parseInt(c.substring(antes.length(), c.length() - despues.length())) + 1;
                    } catch (NumberFormatException e) {
                        return 1;
                    }
                })
                .orElse(1);
        siguiente = Math.max(siguiente, minimo);

        String formato = "%0" + cifras + "d";
        String consecutivo = antes + String.format(formato, siguiente) + despues;
        while (yaExiste.test(consecutivo)) {
            consecutivo = antes + String.format(formato, ++siguiente) + despues;
        }
        return consecutivo;
    }
}
