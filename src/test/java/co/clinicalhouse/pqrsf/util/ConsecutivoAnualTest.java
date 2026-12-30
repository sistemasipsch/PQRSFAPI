package co.clinicalhouse.pqrsf.util;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConsecutivoAnualTest {

    /** Simula la tabla: guarda consecutivos y responde "el mayor con este prefijo". */
    private final List<String> guardados = new ArrayList<>();

    private String radicarA(String base, String fechaHoraColombia) {
        Clock reloj = Clock.fixed(ZonedDateTime.parse(fechaHoraColombia + "-05:00[America/Bogota]").toInstant(),
                java.time.ZoneOffset.UTC); // el servidor puede estar en UTC: igual debe usar la hora de Colombia
        String c = ConsecutivoAnual.siguiente(base, ConsecutivoAnual.anioActual(reloj),
                p -> guardados.stream().filter(x -> x.startsWith(p)).max(String::compareTo).map(Optional::of).orElse(Optional.empty()),
                guardados::contains);
        guardados.add(c);
        return c;
    }

    @Test
    void reiniciaEnCeroYCambiaDeAnioAMedianocheDeColombia() {
        for (int i = 1; i <= 4; i++) radicarA("CH-REI", "2026-12-" + (10 + i) + "T10:00:00");
        assertEquals("CH-REI-2026-00005", radicarA("CH-REI", "2026-12-31T23:59:00"));
        // 01/01/2027 00:00 en Colombia (05:00 UTC)
        assertEquals("CH-REI-2027-00001", radicarA("CH-REI", "2027-01-01T00:00:00"));
        assertEquals("CH-REI-2027-00002", radicarA("CH-REI", "2027-01-01T08:30:00"));
    }

    @Test
    void laNocheDel31SigueSiendoDelAnioViejoAunqueEnUtcYaSeaEnero() {
        radicarA("PQRSF-CH", "2026-12-31T18:00:00");
        // 31/12 21:00 en Colombia = 01/01 02:00 UTC: debe seguir siendo 2026
        assertEquals("PQRSF-CH-2026-00002", radicarA("PQRSF-CH", "2026-12-31T21:00:00"));
    }

    @Test
    void cadaFormularioLlevaSuPropiaNumeracion() {
        radicarA("PQRSF-CH", "2027-03-01T10:00:00");
        radicarA("PQRSF-CH", "2027-03-01T10:00:00");
        assertEquals("CH-REI-2027-00001", radicarA("CH-REI", "2027-03-01T10:00:00"));
    }

    @Test
    void conElAnioAlFinal() {
        List<String> salieron = new ArrayList<>(List.of("TUT-CH-00004-26", "TUT-CH-00009-25"));
        java.util.function.IntFunction<String> siguiente = anio -> ConsecutivoAnual.siguiente("TUT-CH", anio, 1, 5, true,
                patron -> salieron.stream().filter(c -> c.matches(patron.replace("%", "\\d+"))).max(String::compareTo), salieron::contains);
        assertEquals("TUT-CH-00005-26", siguiente.apply(2026));
        assertEquals("TUT-CH-00001-27", siguiente.apply(2027));
        assertEquals(5, ConsecutivoAnual.numeroDe("TUT-CH-00005-26", true));
        assertEquals(5, ConsecutivoAnual.numeroDe("CH-REI-2027-00005", false));
    }
}
