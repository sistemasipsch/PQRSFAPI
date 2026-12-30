package co.clinicalhouse.pqrsf.sla;

import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.sla.SlaPolicy.NivelRiesgo;
import co.clinicalhouse.pqrsf.sla.SlaPolicy.Semaforo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JornadaTest {

    private static final Jornada J = Jornada.PREDETERMINADA; // L-V 8:00 a 12:00 y 14:00 a 18:00 (8 h)

    private static LocalDateTime f(String s) { return LocalDateTime.parse(s); }

    @AfterEach
    void restaurar() { SlaPolicy.configurar(Map.of(), null); }

    @Test
    @DisplayName("Festivos de Colombia 2026 y 2027")
    void festivos() {
        List<LocalDate> f2026 = LocalDate.of(2026, 1, 1).datesUntil(LocalDate.of(2027, 1, 1)).filter(FestivosColombia::es).toList();
        assertEquals(List.of("01-01", "01-12", "03-23", "04-02", "04-03", "05-01", "05-18", "06-08", "06-15", "06-29", "07-20",
                "08-07", "08-17", "10-12", "11-02", "11-16", "12-08", "12-25"), f2026.stream().map(d -> d.toString().substring(5)).toList());
        assertTrue(FestivosColombia.es(LocalDate.of(2027, 3, 25)));
        assertTrue(FestivosColombia.es(LocalDate.of(2027, 1, 11)));
    }

    @Test
    @DisplayName("El plazo salta noches, fines de semana y festivos")
    void limite() {
        assertEquals(f("2026-12-22T10:00"), J.sumar(f("2026-12-21T10:00"), 8 * 60));
        assertEquals(f("2026-12-28T10:00"), J.sumar(f("2026-12-24T10:00"), 8 * 60)); // Navidad + fin de semana
        assertEquals(f("2026-12-21T09:00"), J.sumar(f("2026-12-19T22:30"), 60));     // radicada un sábado en la noche
        assertEquals(f("2026-12-21T18:00"), J.sumar(f("2026-12-21T08:00"), 8 * 60)); // vence al cierre, no al día siguiente
        assertEquals(f("2026-12-21T14:30"), J.sumar(f("2026-12-21T11:30"), 60));     // salta el mediodía
        assertEquals(f("2026-12-21T14:30"), J.sumar(f("2026-12-21T12:40"), 30));     // radicada al mediodía
    }

    @Test
    @DisplayName("Transcurrido y fecha límite coinciden en cualquier momento")
    void coherencia() {
        for (LocalDateTime t = f("2026-12-18T06:10"); t.isBefore(f("2027-01-13T00:00")); t = t.plusMinutes(97)) {
            assertEquals(24 * 60, J.minutosEntre(t, J.sumar(t, 24 * 60)), t.toString());
        }
        assertEquals(60, J.minutosEntre(f("2026-12-21T11:30"), f("2026-12-21T14:30")));
        assertEquals(0, J.minutosEntre(f("2026-12-25T08:00"), f("2026-12-28T08:00")));
    }

    @Test
    @DisplayName("Horarios no válidos y lectura de los guardados con una sola jornada")
    void validacion() {
        assertThrows(IllegalArgumentException.class, () -> Jornada.deCodigo("12345|12:00|08:00|14:00|18:00"));
        assertThrows(IllegalArgumentException.class, () -> Jornada.deCodigo("12345|08:00|14:00|12:00|18:00"));
        assertEquals(1, Jornada.deCodigo("12345|08:00|17:00").tramos().size());
    }

    @Test
    @DisplayName("Semáforo en horas laborales")
    void semaforo() {
        SlaPolicy.configurar(Map.of(), null, Set.of(NivelRiesgo.SIMPLE), J);
        var e = SlaPolicy.evaluar("(P) Petición", "radicado", f("2026-12-18T17:00"), f("2026-12-21T09:00"));
        assertEquals(Semaforo.VERDE, e.semaforo());
        assertEquals("Vence en 46h laborales", e.texto());
        assertTrue(e.laboral());
        assertFalse(SlaPolicy.evaluar("(T) Tutela", "radicado", f("2026-12-18T16:00"), f("2026-12-21T09:00")).laboral());
        var v = SlaPolicy.evaluar("(P) Petición", "radicado", f("2026-12-01T08:00"), f("2026-12-21T09:00"));
        assertEquals(Semaforo.ROJO, v.semaforo());
    }

    @Test
    @DisplayName("Cambiar la configuración no altera las PQRSF ya radicadas")
    void reglasFijas() {
        Pqrsf p = new Pqrsf();
        p.setTipoSolicitud("(P) Petición");
        p.setEstado("radicado");
        p.setFechaRadicacion(LocalDateTime.now().minusHours(1));
        p.fijarReglas(SlaPolicy.vigentes(NivelRiesgo.SIMPLE));
        LocalDateTime limite = SlaPolicy.evaluar(p).fechaLimite();

        SlaPolicy.configurar(Map.of(NivelRiesgo.SIMPLE, 10L), 0.2, Set.of(NivelRiesgo.SIMPLE), J);
        assertEquals(limite, SlaPolicy.evaluar(p).fechaLimite());
        assertFalse(SlaPolicy.evaluar(p).laboral());

        p.fijarReglas(SlaPolicy.vigentes(NivelRiesgo.SIMPLE)); // como una nueva
        assertTrue(SlaPolicy.evaluar(p).laboral());
        assertEquals(10, SlaPolicy.evaluar(p).plazoHoras());
        assertEquals(J, Jornada.deCodigo(p.getSlaJornada()));
    }
}
