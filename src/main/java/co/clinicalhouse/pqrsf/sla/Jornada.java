package co.clinicalhouse.pqrsf.sla;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Horario laboral con el que se cuentan las horas laborales: días de la semana y jornadas del día (mañana y tarde).
 * El tiempo entre una jornada y la otra no cuenta, ni los festivos nacionales.
 */
public record Jornada(Set<DayOfWeek> dias, List<Tramo> tramos) {

    /** Una jornada del día, de {@code inicio} a {@code fin}. */
    public record Tramo(LocalTime inicio, LocalTime fin) {
        public Tramo {
            if (inicio == null || fin == null || !inicio.isBefore(fin)) {
                throw new IllegalArgumentException("En cada jornada, la hora de inicio debe ser anterior a la de fin.");
            }
        }
    }

    /** Lunes a viernes, de 8:00 a. m. a 12:00 m. y de 2:00 a 6:00 p. m. */
    public static final Jornada PREDETERMINADA = new Jornada(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), List.of(
            new Tramo(LocalTime.of(8, 0), LocalTime.of(12, 0)), new Tramo(LocalTime.of(14, 0), LocalTime.of(18, 0))));

    public Jornada {
        if (dias == null || dias.isEmpty()) throw new IllegalArgumentException("Seleccione al menos un día laboral.");
        if (tramos == null || tramos.isEmpty() || tramos.size() > 2) {
            throw new IllegalArgumentException("Indique el horario de la jornada de la mañana y el de la tarde.");
        }
        if (tramos.size() == 2 && tramos.get(1).inicio().isBefore(tramos.get(0).fin())) {
            throw new IllegalArgumentException("La jornada de la tarde debe empezar cuando termine la de la mañana, o después.");
        }
        dias = Set.copyOf(dias);
        tramos = List.copyOf(tramos);
    }

    private boolean laboral(LocalDate dia) {
        return dias.contains(dia.getDayOfWeek()) && !FestivosColombia.es(dia);
    }

    /** Minutos laborales entre dos momentos (0 si `hasta` no es posterior). */
    public long minutosEntre(LocalDateTime desde, LocalDateTime hasta) {
        long total = 0;
        for (LocalDate dia = desde.toLocalDate(); !dia.isAfter(hasta.toLocalDate()); dia = dia.plusDays(1)) {
            if (!laboral(dia)) continue;
            for (Tramo t : tramos) {
                LocalDateTime a = dia.atTime(t.inicio()), b = dia.atTime(t.fin());
                if (desde.isAfter(a)) a = desde;
                if (hasta.isBefore(b)) b = hasta;
                if (a.isBefore(b)) total += Duration.between(a, b).toSeconds();
            }
        }
        return total / 60;
    }

    /** Momento en que se completan esos minutos laborales contados desde `desde`. */
    public LocalDateTime sumar(LocalDateTime desde, long minutos) {
        Duration falta = Duration.ofMinutes(minutos);
        for (LocalDate dia = desde.toLocalDate(); ; dia = dia.plusDays(1)) {
            if (!laboral(dia)) continue;
            for (Tramo t : tramos) {
                LocalDateTime a = dia.atTime(t.inicio()), b = dia.atTime(t.fin());
                if (desde.isAfter(a)) a = desde;
                if (!a.isBefore(b)) continue;
                Duration disponible = Duration.between(a, b);
                if (disponible.compareTo(falta) >= 0) return a.plus(falta);
                falta = falta.minus(disponible);
            }
        }
    }

    /** Fin de la jornada del enésimo día hábil siguiente: el día en que se recibe no cuenta. */
    public LocalDateTime finDelDiaHabil(LocalDateTime desde, int dias) {
        LocalDate dia = desde.toLocalDate();
        for (int faltan = dias; faltan > 0; ) {
            dia = dia.plusDays(1);
            if (laboral(dia)) faltan--;
        }
        return dia.atTime(tramos.get(tramos.size() - 1).fin());
    }

    /** Días como números: «12345» = lunes a viernes. */
    public String numerosDias() {
        return dias.stream().sorted().map(d -> String.valueOf(d.getValue())).collect(Collectors.joining());
    }

    /** Texto con el que se guarda en cada PQRSF: «12345|08:00|12:00|14:00|18:00» (1 = lunes … 7 = domingo). */
    public String codigo() {
        return numerosDias() + tramos.stream().map(t -> "|" + t.inicio() + "|" + t.fin()).collect(Collectors.joining());
    }

    public static Jornada deCodigo(String codigo) {
        String[] p = codigo.split("\\|");
        List<Tramo> tramos = new ArrayList<>();
        for (int i = 1; i + 1 < p.length; i += 2) tramos.add(new Tramo(LocalTime.parse(p[i]), LocalTime.parse(p[i + 1])));
        return new Jornada(diasDe(p[0]), tramos);
    }

    /** «12345» → lunes a viernes. */
    public static Set<DayOfWeek> diasDe(String numeros) {
        Set<DayOfWeek> dias = EnumSet.noneOf(DayOfWeek.class);
        numeros.chars().forEach(c -> dias.add(DayOfWeek.of(c - '0')));
        return dias;
    }
}
