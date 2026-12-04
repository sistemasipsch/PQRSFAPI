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
     * Siguiente consecutivo del año.
     *
     * @param base           prefijo sin año, p. ej. "CH-REI"
     * @param anio           año en curso (en Colombia)
     * @param mayorDelAnio   función que, dado el prefijo del año ("CH-REI-2027-"), devuelve el mayor consecutivo guardado con él
     * @param yaExiste       salvaguarda ante colisiones (datos editados a mano)
     */
    public static String siguiente(String base, int anio, Function<String, Optional<String>> mayorDelAnio,
                                   Predicate<String> yaExiste) {
        String prefijo = prefijoDelAnio(base, anio);
        int siguiente = mayorDelAnio.apply(prefijo)
                .map(String::toUpperCase)
                .filter(c -> c.startsWith(prefijo))
                .map(c -> {
                    try {
                        return Integer.parseInt(c.substring(prefijo.length())) + 1;
                    } catch (NumberFormatException e) {
                        return 1;
                    }
                })
                .orElse(1);

        String consecutivo = String.format("%s%05d", prefijo, siguiente);
        while (yaExiste.test(consecutivo)) {
            consecutivo = String.format("%s%05d", prefijo, ++siguiente);
        }
        return consecutivo;
    }
}
