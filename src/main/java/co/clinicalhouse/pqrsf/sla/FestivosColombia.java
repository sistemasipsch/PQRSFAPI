package co.clinicalhouse.pqrsf.sla;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Festivos nacionales de Colombia (Ley 51 de 1983, «Ley Emiliani»), calculados para cualquier año. */
public final class FestivosColombia {

    private static final Map<Integer, Set<LocalDate>> POR_ANIO = new ConcurrentHashMap<>();

    private FestivosColombia() {}

    public static boolean es(LocalDate dia) {
        return POR_ANIO.computeIfAbsent(dia.getYear(), FestivosColombia::calcular).contains(dia);
    }

    private static Set<LocalDate> calcular(int anio) {
        LocalDate pascua = pascua(anio);
        return new java.util.HashSet<>(java.util.List.of(
                // Fecha fija
                LocalDate.of(anio, 1, 1), LocalDate.of(anio, 5, 1), LocalDate.of(anio, 7, 20),
                LocalDate.of(anio, 8, 7), LocalDate.of(anio, 12, 8), LocalDate.of(anio, 12, 25),
                // Se trasladan al lunes siguiente
                lunes(LocalDate.of(anio, 1, 6)), lunes(LocalDate.of(anio, 3, 19)), lunes(LocalDate.of(anio, 6, 29)),
                lunes(LocalDate.of(anio, 8, 15)), lunes(LocalDate.of(anio, 10, 12)), lunes(LocalDate.of(anio, 11, 1)),
                lunes(LocalDate.of(anio, 11, 11)),
                // Dependen de la Pascua: Jueves y Viernes Santo, Ascensión, Corpus Christi y Sagrado Corazón
                pascua.minusDays(3), pascua.minusDays(2), pascua.plusDays(43), pascua.plusDays(64), pascua.plusDays(71)));
    }

    private static LocalDate lunes(LocalDate f) {
        return f.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    }

    /** Domingo de Pascua (algoritmo gregoriano anónimo). */
    private static LocalDate pascua(int anio) {
        int a = anio % 19, b = anio / 100, c = anio % 100;
        int d = b / 4, e = b % 4, f = (b + 8) / 25, g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int n = h + l - 7 * m + 114;
        return LocalDate.of(anio, n / 31, n % 31 + 1);
    }
}
