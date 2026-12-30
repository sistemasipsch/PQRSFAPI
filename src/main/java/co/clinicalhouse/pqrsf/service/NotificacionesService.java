package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.NotificacionDTO;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.TrazaPqrsf;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.EncuestaSatisfaccionRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.repository.TrazaPqrsfRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import co.clinicalhouse.pqrsf.sla.SlaPolicy.Semaforo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Notificaciones de la campanilla. No se guardan aparte: se arman con lo ocurrido en los últimos días
 * (solicitudes nuevas, asignaciones, semáforo, reintegros y encuestas) según los permisos y sedes de cada usuario.
 */
@Service
public class NotificacionesService {

    private static final int DIAS = 7;
    private static final int MAXIMO = 40;

    private final PqrsfRepository pqrsfRepository;
    private final TrazaPqrsfRepository trazaRepository;
    private final ReintegroRepository reintegroRepository;
    private final EncuestaSatisfaccionRepository encuestaRepository;
    private final UsuarioRepository usuarioRepository;
    private final PermisoService permisos;
    private final co.clinicalhouse.pqrsf.repository.TutelaRepository tutelaRepository;

    public NotificacionesService(PqrsfRepository pqrsfRepository, TrazaPqrsfRepository trazaRepository,
                                 ReintegroRepository reintegroRepository, EncuestaSatisfaccionRepository encuestaRepository,
                                 UsuarioRepository usuarioRepository, PermisoService permisos,
                                 co.clinicalhouse.pqrsf.repository.TutelaRepository tutelaRepository) {
        this.tutelaRepository = tutelaRepository;
        this.pqrsfRepository = pqrsfRepository;
        this.trazaRepository = trazaRepository;
        this.reintegroRepository = reintegroRepository;
        this.encuestaRepository = encuestaRepository;
        this.usuarioRepository = usuarioRepository;
        this.permisos = permisos;
    }

    /** Las más recientes primero. alcanceDe: sedes en las que tiene cada permiso (null = todas). */
    @Transactional(readOnly = true)
    public List<NotificacionDTO> listar(String correo, java.util.function.Function<Permiso, Set<String>> alcanceDe) {
        Usuario u = usuarioRepository.findByCorreo(correo).orElse(null);
        if (u == null) return List.of();
        Set<Permiso> puede = permisos.permisosDe(u);
        LocalDateTime ahora = LocalDateTime.now();
        LocalDateTime desde = ahora.minusDays(DIAS);
        LocalDateTime vistas = u.getNotificacionesVistasEl();
        List<NotificacionDTO> lista = new ArrayList<>();

        if (puede.contains(Permiso.LISTAR_PQRSF)) {
            Set<String> alcance = alcanceDe.apply(Permiso.LISTAR_PQRSF);
            // Las que radicó él mismo no se le notifican
            pqrsfRepository.findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(desde).stream()
                    .filter(p -> AlcanceSedes.visible(alcance, p.getSede()) && !correo.equalsIgnoreCase(p.getRadicadoPor()))
                    .limit(MAXIMO)
                    .forEach(p -> lista.add(de("NUEVA_PQRSF", p.getId(), (tipo(p).startsWith("Reclamo") ? "Nuevo " : "Nueva ") + tipo(p) + ": " + p.getConsecutivo(),
                            ubicacion(p.getSede(), p.getArea()), p.getFechaRadicacion(), vistas)));

            Set<Long> yaAsignadas = new HashSet<>(); // si se reasignó varias veces, solo la última
            for (TrazaPqrsf t : trazaRepository.findAsignacionesDe(u.getNombre(), desde)) {
                Pqrsf p = t.getPqrsf();
                if (!yaAsignadas.add(p.getId()) || correo.equalsIgnoreCase(t.getUsuarioResponsable())
                        || !AlcanceSedes.visible(alcance, p.getSede())) continue;
                lista.add(de("ASIGNADA", p.getId(), "Le asignaron " + p.getConsecutivo(),
                        tipo(p) + " · " + ubicacion(p.getSede(), p.getArea()), t.getFechaRegistro(), vistas));
            }

            // Semáforo: al encargado y a quien asigna responsables
            boolean asigna = puede.contains(Permiso.RESPONSABLE_PQRSF);
            for (Pqrsf p : pqrsfRepository.findAbiertas()) {
                boolean aCargo = u.getNombre().equalsIgnoreCase(p.getResponsableAsignado());
                if (!(aCargo || asigna) || !AlcanceSedes.visible(alcance, p.getSede())) continue;
                SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
                boolean vencida = sla.semaforo() == Semaforo.ROJO;
                if (!vencida && sla.semaforo() != Semaforo.AMARILLO) continue;
                LocalDateTime cuando = vencida ? sla.fechaLimite() : sla.fechaAlerta();
                if (cuando.isBefore(desde)) continue;
                lista.add(de(vencida ? "VENCIDA" : "POR_VENCER", p.getId(),
                        p.getConsecutivo() + (vencida ? " se venció sin solución" : " está por vencer"),
                        sla.texto() + " · " + (aCargo ? "A su cargo" : "Encargado: " + p.getResponsableAsignado()), cuando, vistas));
            }
        }

        if (puede.contains(Permiso.LISTAR_REINTEGROS)) {
            Set<String> alcance = alcanceDe.apply(Permiso.LISTAR_REINTEGROS);
            reintegroRepository.findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(desde).stream()
                    .filter(r -> AlcanceSedes.visible(alcance, r.getSede()) && !correo.equalsIgnoreCase(r.getRadicadoPor())).limit(MAXIMO)
                    .forEach(r -> lista.add(de("NUEVO_REINTEGRO", r.getId(), "Nueva solicitud de reintegro: " + r.getConsecutivo(),
                            ubicacion(r.getSede(), null), r.getFechaRadicacion(), vistas)));
        }
        if (puede.contains(Permiso.LISTAR_ENCUESTAS)) {
            Set<String> alcance = alcanceDe.apply(Permiso.LISTAR_ENCUESTAS);
            encuestaRepository.findByFechaRegistroGreaterThanEqualOrderByFechaRegistroDesc(desde).stream()
                    .filter(e -> AlcanceSedes.visible(alcance, e.getSede()) && !correo.equalsIgnoreCase(e.getRadicadoPor())).limit(MAXIMO)
                    .forEach(e -> lista.add(de("NUEVA_ENCUESTA", e.getId(), "Nueva encuesta de satisfacción: " + e.getConsecutivo(),
                            ubicacion(e.getSede(), null) + " · " + e.getServicio(), e.getFechaRegistro(), vistas)));
        }

        if (puede.contains(Permiso.LISTAR_TUTELAS) || puede.contains(Permiso.ESPERA_TUTELAS)) agregarTutelas(lista, u, puede, alcanceDe, desde, vistas);

        return lista.stream().sorted(Comparator.comparing(NotificacionDTO::fecha).reversed()).limit(MAXIMO).toList();
    }

    private void agregarTutelas(List<NotificacionDTO> lista, Usuario u, Set<Permiso> puede, java.util.function.Function<Permiso, Set<String>> alcanceDe,
                                LocalDateTime desde, LocalDateTime vistas) {
        boolean conLista = puede.contains(Permiso.LISTAR_TUTELAS), espera = puede.contains(Permiso.ESPERA_TUTELAS);
        Set<String> enLista = conLista ? alcanceDe.apply(Permiso.LISTAR_TUTELAS) : Set.of();
        Set<String> enEspera = espera ? alcanceDe.apply(Permiso.ESPERA_TUTELAS) : Set.of();
        if (conLista) {
            tutelaRepository.findByFechaRadicacionGreaterThanEqualOrderByFechaRadicacionDesc(desde).stream()
                    .filter(t -> AlcanceSedes.visible(enLista, t.getSede()) && !u.getCorreo().equalsIgnoreCase(t.getRadicadoPor())).limit(MAXIMO)
                    .forEach(t -> lista.add(de("NUEVA_TUTELA", t.getId(), t.getTipo().getNombre() + ": " + t.getConsecutivo(),
                            ubicacion(t.getSede(), null) + " · " + t.getEntidad(), t.getFechaRadicacion(), vistas)));
        }
        boolean asigna = puede.contains(Permiso.RESPONSABLE_TUTELAS);
        for (var t : tutelaRepository.findAbiertas()) {
            boolean radicada = t.radicada();
            if (radicada ? !conLista || !AlcanceSedes.visible(enLista, t.getSede()) : !espera || !AlcanceSedes.visible(enEspera, t.getSede())) continue;
            boolean aCargo = u.getNombre().equalsIgnoreCase(t.getResponsableAsignado());
            String nombre = radicada ? t.getConsecutivo() : (t.getTipo() == null ? "Un correo oficial" : t.getTipo().getNombre()) + " en la sala de espera";
            if (!radicada && !t.getFechaRecepcion().isBefore(desde) && !u.getCorreo().equalsIgnoreCase(t.getRadicadoPor())) {
                lista.add(de("TUTELA_EN_ESPERA", t.getId(), "Por revisar: " + (t.getTipo() == null ? "correo de una entidad pública" : t.getTipo().getNombre()),
                        t.getEntidad() == null ? "Sala de espera de tutelas" : t.getEntidad(), t.getFechaRecepcion(), vistas));
            }
            if (aCargo && t.getAsignadaEl() != null && !t.getAsignadaEl().isBefore(desde) && !u.getCorreo().equalsIgnoreCase(t.getAsignadaPor())) {
                lista.add(de("TUTELA_ASIGNADA", t.getId(), "Le asignaron " + nombre, t.getEntidad() == null ? "Tutelas" : t.getEntidad(), t.getAsignadaEl(), vistas));
            }
            if (!aCargo && !asigna && radicada) continue;
            SlaPolicy.Evaluacion sla = co.clinicalhouse.pqrsf.dto.TutelaResponseDTO.semaforo(t);
            boolean vencida = sla.semaforo() == Semaforo.ROJO;
            LocalDateTime cuando = vencida ? sla.fechaLimite() : sla.fechaAlerta();
            if ((!vencida && sla.semaforo() != Semaforo.AMARILLO) || cuando.isBefore(desde)) continue;
            lista.add(de(vencida ? "TUTELA_VENCIDA" : "TUTELA_POR_VENCER", t.getId(), nombre + (vencida ? " se venció sin respuesta" : " está por vencer"),
                    sla.texto() + " · " + (aCargo ? "A su cargo" : "Encargado: " + t.getResponsableAsignado()), cuando, vistas));
        }
    }

    @Transactional
    public void marcarVistas(String correo) {
        usuarioRepository.marcarNotificacionesVistas(correo, LocalDateTime.now());
    }

    private static NotificacionDTO de(String tipo, Long id, String titulo, String detalle, LocalDateTime fecha, LocalDateTime vistas) {
        return new NotificacionDTO(tipo, id, titulo, detalle, fecha, vistas == null || fecha.isAfter(vistas));
    }

    /** "(Q) Queja" → "Queja". */
    private static String tipo(Pqrsf p) {
        String t = p.getTipoSolicitud() == null ? "" : p.getTipoSolicitud().replaceFirst("^\\([A-Z]\\)\\s*", "").trim();
        return t.isEmpty() ? "PQRSF" : t;
    }

    private static String ubicacion(String sede, String area) {
        String s = sede == null || sede.isBlank() ? "Sin sede" : sede;
        return area == null || area.isBlank() ? s : s + " · " + area;
    }
}
