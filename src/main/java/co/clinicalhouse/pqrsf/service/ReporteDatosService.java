package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ReporteDatosDTO.*;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Filas de los reportes por módulo. {@code alcance}: sedes que ve el usuario ({@code null} = todas); ver {@link AlcanceSedes}. */
@Service
@Transactional(readOnly = true)
public class ReporteDatosService {

    private static final String SOLUCIONADO = "solucionado";

    @PersistenceContext
    private EntityManager em;

    public List<PqrsfItem> pqrsf(LocalDate desde, LocalDate hasta, Set<String> alcance, boolean conSede, boolean conArea, boolean conResponsable) {
        Movimientos m = movimientos("TrazaPqrsf", "pqrsf");
        return delPeriodo(Pqrsf.class, "fechaRadicacion", desde, hasta).stream().filter(p -> AlcanceSedes.visible(alcance, p.getSede())).map(p -> {
            SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
            return new PqrsfItem(p.getFechaRadicacion(), p.getTipoSolicitud(), sla.riesgo().name(), conSede ? p.getSede() : null,
                    conArea ? p.getArea() : null, conResponsable ? p.getResponsableAsignado() : null, p.getEstado(), sla.semaforo().name(),
                    p.getPacEntidad(), p.getMedioRespuesta(), p.getOrigen(), p.getEnteControl(),
                    m.tiempos(p.getId(), p.getEstado(), p.getInicioPlazo(), sla.fechaLimite(), p.getFechaActualizacion()));
        }).toList();
    }

    public List<ReintegroItem> reintegros(LocalDate desde, LocalDate hasta, Set<String> alcance, boolean conSede, boolean conResponsable) {
        Movimientos m = movimientos("ReintegroTraza", "reintegro");
        return delPeriodo(Reintegro.class, "fechaRadicacion", desde, hasta).stream().filter(r -> AlcanceSedes.visible(alcance, r.getSede()))
                .map(r -> new ReintegroItem(r.getFechaRadicacion(), conSede ? r.getSede() : null, conResponsable ? r.getResponsableAsignado() : null,
                        r.getEstado(), SlaPolicy.urgenciaReintegro(r.getEstado(), r.getFechaRadicacion()).name(), r.getServicioAdquirido(),
                        r.getPagadorTipoPersona(), r.getOrigen(),
                        // No tienen un plazo propio: no se dice si fueron a tiempo
                        m.tiempos(r.getId(), r.getEstado(), r.getFechaRadicacion(), null, r.getFechaActualizacion()))).toList();
    }

    /** Solo las radicadas: lo que está en la sala de espera o se canceló allí no tiene fecha de radicación. */
    public List<TutelaItem> tutelas(LocalDate desde, LocalDate hasta, Set<String> alcance, boolean conSede, boolean conResponsable) {
        Movimientos m = movimientos("TutelaTraza", "tutela");
        return delPeriodo(Tutela.class, "fechaRadicacion", desde, hasta).stream().filter(t -> AlcanceSedes.visible(alcance, t.getSede()))
                .map(t -> new TutelaItem(t.getFechaRadicacion(), t.getTipo() == null ? null : t.getTipo().getNombre(),
                        t.getTipo() == null ? null : t.getTipo().getClase(), t.getEntidad(), conSede ? t.getSede() : null,
                        conResponsable ? t.getResponsableAsignado() : null, t.getEstado(), TutelaResponseDTO.semaforo(t).semaforo().name(), t.getOrigen(),
                        m.tiempos(t.getId(), t.getEstado(), t.getFechaRecepcion(), t.getFechaLimite(), t.getFechaActualizacion()))).toList();
    }

    public List<EncuestaItem> satisfaccion(LocalDate desde, LocalDate hasta, Set<String> alcance, boolean conSede) {
        return delPeriodo(EncuestaSatisfaccion.class, "fechaRegistro", desde, hasta).stream().filter(e -> AlcanceSedes.visible(alcance, e.getSede()))
                .map(e -> new EncuestaItem(e.getFechaRegistro(), conSede ? e.getSede() : null, e.getServicio(), e.getEntidad(), e.getProfesional(),
                        e.getAtencionAsistencial(), e.getAtencionAsistencial2(), e.getCanales(), e.getExperienciaGlobal(), e.getRecomendaria(),
                        e.getOrigen())).toList();
    }

    private <T> List<T> delPeriodo(Class<T> entidad, String fecha, LocalDate desde, LocalDate hasta) {
        String nombre = entidad.getSimpleName();
        return em.createQuery("SELECT x FROM " + nombre + " x WHERE x." + fecha + " >= :desde AND x." + fecha + " < :hasta ORDER BY x.id", entidad)
                .setParameter("desde", (desde == null ? LocalDate.of(1900, 1, 1) : desde).atStartOfDay())
                .setParameter("hasta", (hasta == null ? LocalDate.of(9000, 1, 1) : hasta.plusDays(1)).atStartOfDay()).getResultList();
    }

    /** Cuándo se revisó por primera vez y cuándo se solucionó cada solicitud, según su trazabilidad. */
    private record Movimientos(Map<Long, LocalDateTime> revisadas, Map<Long, LocalDateTime> solucionadas) {

        Tiempos tiempos(Long id, String estado, LocalDateTime inicio, LocalDateTime limite, LocalDateTime actualizada) {
            LocalDateTime revisada = revisadas.get(id);
            // Las muy antiguas pueden no tener el movimiento: queda la última actualización
            LocalDateTime fin = SOLUCIONADO.equalsIgnoreCase(estado) ? solucionadas.getOrDefault(id, actualizada) : null;
            return new Tiempos(inicio, fin, minutos(inicio, revisada), minutos(inicio, fin), fin == null || limite == null ? null : !fin.isAfter(limite));
        }

        private static Long minutos(LocalDateTime inicio, LocalDateTime fin) {
            return inicio == null || fin == null ? null : Math.max(0, Duration.between(inicio, fin).toMinutes());
        }
    }

    private Movimientos movimientos(String traza, String campo) {
        return new Movimientos(
                fechas("SELECT t." + campo + ".id, MIN(t.fechaRegistro) FROM " + traza + " t WHERE LOWER(t.estadoAnterior) = 'radicado' "
                        + "AND LOWER(t.estadoNuevo) <> 'radicado' GROUP BY t." + campo + ".id"),
                fechas("SELECT t." + campo + ".id, MAX(t.fechaRegistro) FROM " + traza + " t WHERE LOWER(t.estadoNuevo) = 'solucionado' "
                        + "AND (t.estadoAnterior IS NULL OR LOWER(t.estadoAnterior) <> 'solucionado') GROUP BY t." + campo + ".id"));
    }

    private Map<Long, LocalDateTime> fechas(String consulta) {
        Map<Long, LocalDateTime> mapa = new HashMap<>();
        em.createQuery(consulta, Object[].class).getResultList().forEach(f -> mapa.put((Long) f[0], (LocalDateTime) f[1]));
        return mapa;
    }
}
