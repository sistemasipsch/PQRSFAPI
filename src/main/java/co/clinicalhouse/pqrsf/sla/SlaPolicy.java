package co.clinicalhouse.pqrsf.sla;

import co.clinicalhouse.pqrsf.model.Pqrsf;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Política institucional de semaforización automática por nivel de riesgo.
 *
 *  - Riesgo SIMPLE      (Petición, Sugerencia, Felicitación) → 2 días (48 horas)
 *  - Riesgo PRIORIZADO  (Queja, Reclamo)                     → 1 día  (24 horas)
 *  - Riesgo VITAL       (Tutela)                             → 24 horas
 *
 * Semáforo:
 *  - VERDE      → se ha consumido menos del 50% del plazo
 *  - AMARILLO   → se ha consumido el 50% o más del plazo, aún sin vencer
 *  - ROJO       → plazo vencido sin solución
 *  - FINALIZADO → solicitud solucionada
 *
 * El plazo corre desde la radicación; si la solicitud llegó por correo, desde la fecha del correo: la sala de espera también cuenta.
 *
 * Cada nivel cuenta su plazo en horas corridas o en horas laborales ({@link Jornada}). La PQRSF guarda al radicarse las
 * {@link Reglas} vigentes, así que un cambio en la configuración solo afecta a las que se radiquen después.
 */
public final class SlaPolicy {

    public static final double UMBRAL_ALERTA_PREDETERMINADO = 0.5;

    /** Plazos vigentes (horas) configurados desde el panel. Si un nivel no está, se usa el predeterminado. */
    private static final Map<NivelRiesgo, Long> PLAZOS = new ConcurrentHashMap<>();
    private static volatile double umbralAlerta = UMBRAL_ALERTA_PREDETERMINADO;
    /** Niveles cuyo plazo se cuenta en horas laborales; los demás, en horas corridas. */
    private static volatile Set<NivelRiesgo> laborales = Set.of();
    private static volatile Jornada jornada = Jornada.PREDETERMINADA;

    private SlaPolicy() {}

    /**
     * Aplica la configuración guardada desde el panel (Configuración → Tiempos de respuesta).
     * Con un mapa vacío / umbral nulo se restauran los valores predeterminados.
     */
    public static void configurar(Map<NivelRiesgo, Long> plazosHoras, Double umbral) {
        configurar(plazosHoras, umbral, Set.of(), Jornada.PREDETERMINADA);
    }

    public static void configurar(Map<NivelRiesgo, Long> plazosHoras, Double umbral, Set<NivelRiesgo> nivelesLaborales, Jornada horario) {
        laborales = Set.copyOf(nivelesLaborales);
        jornada = horario;
        PLAZOS.clear();
        if (plazosHoras != null) {
            plazosHoras.forEach((nivel, horas) -> {
                if (nivel != null && horas != null && horas > 0) PLAZOS.put(nivel, horas);
            });
        }
        umbralAlerta = umbral != null && umbral > 0 && umbral < 1 ? umbral : UMBRAL_ALERTA_PREDETERMINADO;
    }

    public static double getUmbralAlerta() { return umbralAlerta; }
    public static Jornada getJornada() { return jornada; }
    public static boolean esLaboral(NivelRiesgo nivel) { return laborales.contains(nivel); }

    /** Cómo se cuenta el plazo de una solicitud. {@code jornada} null = horas corridas. */
    public record Reglas(long plazoHoras, double umbral, Jornada jornada) {}

    /** Reglas configuradas hoy para el nivel: las que se le guardan a una PQRSF nueva. */
    public static Reglas vigentes(NivelRiesgo nivel) {
        return new Reglas(nivel.getPlazoHoras(), umbralAlerta, esLaboral(nivel) ? jornada : null);
    }

    /** Las reglas con las que se radicó la PQRSF; si aún no las tiene guardadas, las vigentes. */
    private static Reglas reglasDe(Pqrsf p) {
        if (p.getSlaPlazoHoras() == null) return vigentes(riesgoPara(p.getTipoSolicitud()));
        return new Reglas(p.getSlaPlazoHoras(), p.getSlaUmbral(),
                p.getSlaJornada() == null ? null : Jornada.deCodigo(p.getSlaJornada()));
    }

    public enum NivelRiesgo {
        SIMPLE("Riesgo simple", 48),
        PRIORIZADO("Riesgo priorizado", 24),
        VITAL("Riesgo vital", 24);

        private final String etiqueta;
        private final long plazoPredeterminadoHoras;

        NivelRiesgo(String etiqueta, long plazoHoras) {
            this.etiqueta = etiqueta;
            this.plazoPredeterminadoHoras = plazoHoras;
        }

        public String getEtiqueta() { return etiqueta; }
        public long getPlazoPredeterminadoHoras() { return plazoPredeterminadoHoras; }

        /** Plazo vigente: el configurado desde el panel o, si no hay, el predeterminado. */
        public long getPlazoHoras() { return PLAZOS.getOrDefault(this, plazoPredeterminadoHoras); }
    }

    public enum Semaforo { VERDE, AMARILLO, ROJO, FINALIZADO }

    /** Determina el nivel de riesgo a partir del tipo de solicitud ("(Q) Queja", "Tutela", etc.). */
    public static NivelRiesgo riesgoPara(String tipoSolicitud) {
        String t = tipoSolicitud == null ? "" : tipoSolicitud.trim().toLowerCase();
        if (t.contains("tutela") || t.startsWith("(t)")) {
            return NivelRiesgo.VITAL;
        }
        if (t.contains("queja") || t.contains("reclamo") || t.startsWith("(q)") || t.startsWith("(r)")) {
            return NivelRiesgo.PRIORIZADO;
        }
        return NivelRiesgo.SIMPLE;
    }

    public static Evaluacion evaluar(Pqrsf p) {
        return evaluar(riesgoPara(p.getTipoSolicitud()), reglasDe(p), p.getEstado(), p.getInicioPlazo(), LocalDateTime.now());
    }

    public static Evaluacion evaluar(String tipo, String estado, LocalDateTime radicacion, LocalDateTime ahora) {
        NivelRiesgo riesgo = riesgoPara(tipo);
        return evaluar(riesgo, vigentes(riesgo), estado, radicacion, ahora);
    }

    static Evaluacion evaluar(NivelRiesgo riesgo, Reglas reglas, String estado, LocalDateTime radicacion, LocalDateTime ahora) {
        Jornada horario = reglas.jornada();
        LocalDateTime inicio = radicacion != null ? radicacion : ahora;
        long minutosPlazo = reglas.plazoHoras() * 60;
        long minutosAlerta = Math.round(minutosPlazo * reglas.umbral());
        LocalDateTime limite = horario == null ? inicio.plusMinutes(minutosPlazo) : horario.sumar(inicio, minutosPlazo);
        LocalDateTime alerta = horario == null ? inicio.plusMinutes(minutosAlerta) : horario.sumar(inicio, minutosAlerta);
        long minutosTranscurridos = horario == null
                ? Math.max(0, Duration.between(inicio, ahora).toMinutes()) : horario.minutosEntre(inicio, ahora);
        long minutosRestantes = minutosPlazo - minutosTranscurridos;

        boolean solucionado = estado != null && "solucionado".equalsIgnoreCase(estado.trim());
        Semaforo semaforo;
        String texto;

        if (solucionado) {
            semaforo = Semaforo.FINALIZADO;
            texto = "Solucionado";
        } else if (minutosRestantes <= 0) {
            semaforo = Semaforo.ROJO;
            texto = "Vencida hace " + duracion(-minutosRestantes, horario != null);
        } else if ((double) minutosTranscurridos / minutosPlazo >= reglas.umbral()) {
            semaforo = Semaforo.AMARILLO;
            texto = "Vence en " + duracion(minutosRestantes, horario != null);
        } else {
            semaforo = Semaforo.VERDE;
            texto = "Vence en " + duracion(minutosRestantes, horario != null);
        }

        return new Evaluacion(riesgo, semaforo, limite, minutosTranscurridos, minutosRestantes, texto,
                reglas.plazoHoras(), horario != null, alerta);
    }

    /** Semáforo de lo que tiene una fecha límite propia (tutelas y entes de control): la fija el juez o el ente, no el nivel de riesgo. */
    public static Evaluacion evaluarHasta(LocalDateTime inicio, LocalDateTime limite, String estado, LocalDateTime ahora) {
        long plazo = Math.max(1, Duration.between(inicio, limite).toMinutes());
        long transcurridos = Math.max(0, Duration.between(inicio, ahora).toMinutes());
        long restantes = Duration.between(ahora, limite).toMinutes();
        Semaforo semaforo;
        String texto;
        if (estado != null && "solucionado".equalsIgnoreCase(estado.trim())) {
            semaforo = Semaforo.FINALIZADO;
            texto = "Solucionado";
        } else if (!ahora.isBefore(limite)) {
            semaforo = Semaforo.ROJO;
            texto = "Vencida hace " + duracion(-restantes, false);
        } else {
            semaforo = (double) transcurridos / plazo >= umbralAlerta ? Semaforo.AMARILLO : Semaforo.VERDE;
            texto = "Vence en " + duracion(restantes, false);
        }
        return new Evaluacion(NivelRiesgo.VITAL, semaforo, limite, transcurridos, restantes, texto, plazo / 60, false,
                inicio.plusMinutes(Math.round(plazo * umbralAlerta)));
    }

    /** Horas restantes a partir de las cuales los indicadores del panel pasan a rojo. */
    public static final long HORAS_URGENTE = 10;

    /**
     * Color de los indicadores del panel: verde al inicio, amarillo (naranja) desde el umbral de alerta y
     * rojo cuando faltan {@link #HORAS_URGENTE} horas o menos. No cambia el semáforo de reportes y correos,
     * donde ROJO significa vencida.
     */
    public static Semaforo urgencia(Evaluacion e) {
        if (e.semaforo() == Semaforo.FINALIZADO) return Semaforo.FINALIZADO;
        return e.minutosRestantes() <= HORAS_URGENTE * 60 ? Semaforo.ROJO : e.semaforo();
    }

    /** Los reintegros no tienen un plazo propio: su color usa el de riesgo simple (el que no es queja, reclamo ni tutela). */
    public static Semaforo urgenciaReintegro(String estado, LocalDateTime radicacion) {
        return urgencia(evaluar(null, estado, radicacion, LocalDateTime.now()));
    }

    /** Las horas laborales no se pasan a días: un día laboral no tiene 24 horas y se prestaría a confusión. */
    private static String duracion(long minutos, boolean laboral) {
        if (!laboral) return formatearDuracion(minutos);
        long horas = minutos / 60;
        return (horas >= 10 ? horas + "h" : horas > 0 ? horas + "h " + minutos % 60 + "m" : minutos + "m") + " laborales";
    }

    public static String formatearDuracion(long minutos) {
        long m = Math.abs(minutos);
        long dias = m / (60 * 24);
        long horas = (m % (60 * 24)) / 60;
        long mins = m % 60;
        if (dias > 0) return dias + "d " + horas + "h";
        if (horas > 0) return horas + "h " + mins + "m";
        return mins + "m";
    }

    public record Evaluacion(
            NivelRiesgo riesgo,
            Semaforo semaforo,
            LocalDateTime fechaLimite,
            long minutosTranscurridos,
            long minutosRestantes,
            String texto,
            long plazoHoras,
            boolean laboral,            // el plazo y los minutos se cuentan en horas laborales
            LocalDateTime fechaAlerta   // cuándo pasa a «por vencer»
    ) {}
}
