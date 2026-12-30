package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.mail.EmailTemplates;
import co.clinicalhouse.pqrsf.model.AlertaSla;
import co.clinicalhouse.pqrsf.model.AlertaSla.Tipo;
import co.clinicalhouse.pqrsf.model.Area;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.TrazaPqrsf;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.AlertaSlaRepository;
import co.clinicalhouse.pqrsf.repository.AreaRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.TrazaPqrsfRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import co.clinicalhouse.pqrsf.sla.SlaPolicy.Semaforo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Avisos automáticos del semáforo por correo. Cada PQRSF sin solución recibe como máximo tres:
 * <ol>
 *   <li>Cuando faltan 10 horas para la fecha límite: al encargado.</li>
 *   <li>Cuando faltan 7 horas: al encargado y al jefe del área.</li>
 *   <li>Cuando se vence sin solución: a los dos.</li>
 * </ol>
 * Si la solicitud se soluciona antes, no se envía nada más. Si no hay encargado o el área no tiene jefe, el aviso llega al
 * Jefe SIAU, para que nunca se pierda. Si el servidor estuvo apagado a esa hora, sale apenas vuelve el aviso que toque.
 * Lo pendiente para una misma persona va en un solo correo. Un aviso cuenta como enviado solo si el correo salió.
 */
@Service
public class AlertasSemaforoService {

    private static final Logger log = LoggerFactory.getLogger(AlertasSemaforoService.class);
    private static final String AUTOR = "SEMAFORO_AUTOMATICO";

    private final PqrsfRepository pqrsfRepository;
    private final AlertaSlaRepository alertaRepository;
    private final AreaRepository areaRepository;
    private final UsuarioRepository usuarioRepository;
    private final TrazaPqrsfRepository trazaRepository;
    private final EmailService emailService;
    private final TransactionTemplate transaccion;

    @Value("${app.alertas.habilitadas:true}")
    private boolean habilitadas;

    @Value("${app.mail.siau-chief-email:siau@clinicalhouse.co}")
    private String correoJefeSiau;

    @Value("${app.public-url:}")
    private String urlPublica;

    public AlertasSemaforoService(PqrsfRepository pqrsfRepository, AlertaSlaRepository alertaRepository,
                                  AreaRepository areaRepository, UsuarioRepository usuarioRepository,
                                  TrazaPqrsfRepository trazaRepository, EmailService emailService,
                                  TransactionTemplate transaccion) {
        this.pqrsfRepository = pqrsfRepository;
        this.alertaRepository = alertaRepository;
        this.areaRepository = areaRepository;
        this.usuarioRepository = usuarioRepository;
        this.trazaRepository = trazaRepository;
        this.emailService = emailService;
        this.transaccion = transaccion;
    }

    /** Correos de la prueba: el primer aviso al encargado, el segundo al encargado y al jefe, y el de vencida al encargado. */
    public static final int CORREOS_PRUEBA = 4;

    /** Horas antes de la fecha límite en que sale el primer aviso (encargado) y el segundo (encargado y jefe). */
    @Value("${app.alertas.horas-encargado:10}")
    private long horasEncargado;

    @Value("${app.alertas.horas-jefe:7}")
    private long horasJefe;

    /** Última revisión completa (null si el servidor aún no ha hecho ninguna desde que arrancó). */
    private volatile LocalDateTime ultimaRevision;

    /**
     * Un aviso para una persona. {@code numero}: primer aviso, segundo o tercero (ya se venció). {@code aCargo}: es el encargado; si no, lo recibe como jefe.
     * {@code sinEncargado}: nadie tiene a cargo la solicitud. {@code tambienAlJefe}: al jefe se le avisó en este mismo momento.
     */
    public record Aviso(Pqrsf pqrsf, int numero, boolean aCargo, boolean sinEncargado, boolean tambienAlJefe) {}

    private record Persona(String correo, String nombre) {}

    @Scheduled(cron = "${app.alertas.cron:0 */5 * * * *}")
    public void revisar() {
        if (!habilitadas || !emailService.correoHabilitado()) return;
        try {
            enviarPendientes();
        } catch (RuntimeException e) {
            log.error("No se pudo completar la revisión de alertas del semáforo", e);
        }
    }

    private void enviarPendientes() {
        Map<Pqrsf, Integer> enAlerta = new LinkedHashMap<>();
        for (Pqrsf p : pqrsfRepository.findAbiertas()) {
            int numero = avisoQueToca(SlaPolicy.evaluar(p));
            if (numero > 0) enAlerta.put(p, numero);
        }
        ultimaRevision = LocalDateTime.now();
        if (enAlerta.isEmpty()) return;

        Map<Long, List<AlertaSla>> enviadas = alertaRepository.findByPqrsfIdIn(enAlerta.keySet().stream().map(Pqrsf::getId).toList())
                .stream().collect(Collectors.groupingBy(AlertaSla::getPqrsfId));

        List<Usuario> activos = usuarioRepository.findByActivoTrueOrderByNombreAsc();
        Map<String, Area> areas = new LinkedHashMap<>();
        areaRepository.findAll().forEach(a -> areas.put(minusculas(a.getNombre()), a));

        Map<Persona, List<Aviso>> porPersona = new LinkedHashMap<>();
        enAlerta.forEach((p, numero) -> avisosDe(p, numero, enviadas.getOrDefault(p.getId(), List.of()), areas, activos)
                .forEach((persona, aviso) -> porPersona.computeIfAbsent(persona, k -> new ArrayList<>()).add(aviso)));
        if (porPersona.isEmpty()) return;
        long enviados = porPersona.entrySet().stream().filter(e -> enviar(e.getKey(), e.getValue())).count();
        log.info("Alertas del semáforo: {} de {} correo(s) enviado(s).", enviados, porPersona.size());
    }

    /** 0 = aún no se avisa, 1 = primer aviso, 2 = segundo, 3 = se venció. En plazos muy cortos, desde la mitad y desde el último tercio. */
    private int avisoQueToca(SlaPolicy.Evaluacion sla) {
        if (sla.semaforo() == Semaforo.FINALIZADO) return 0;
        if (sla.semaforo() == Semaforo.ROJO) return 3;
        long plazo = sla.plazoHoras() * 60;
        if (sla.minutosRestantes() <= Math.min(horasJefe * 60, plazo / 3)) return 2;
        return sla.minutosRestantes() <= Math.min(horasEncargado * 60, plazo / 2) ? 1 : 0;
    }

    /** Avisos que tocan ahora para una solicitud y que esas personas aún no han recibido. Si el encargado es también el jefe, recibe uno solo. */
    private Map<Persona, Aviso> avisosDe(Pqrsf p, int numero, List<AlertaSla> enviadas, Map<String, Area> areas, List<Usuario> activos) {
        Persona jefeSiau = activos.stream().filter(u -> minusculas(u.getCorreo()).equals(minusculas(correoJefeSiau)))
                .findFirst().map(AlertasSemaforoService::persona).orElseGet(() -> new Persona(minusculas(correoJefeSiau), "Jefe SIAU"));
        Persona encargado = encargado(p, activos);
        boolean sinEncargado = encargado == null;

        Map<Persona, Aviso> avisos = new LinkedHashMap<>();
        if (numero == 1) {
            avisos.put(sinEncargado ? jefeSiau : encargado, new Aviso(p, 1, !sinEncargado, sinEncargado, false));
        } else {
            List<Persona> jefes = jefes(p, areas, activos);
            if (jefes.isEmpty()) jefes = List.of(jefeSiau);
            boolean hayOtroJefe = jefes.stream().anyMatch(j -> !j.equals(encargado));
            if (!sinEncargado) avisos.put(encargado, new Aviso(p, numero, true, false, hayOtroJefe));
            jefes.forEach(jefe -> avisos.putIfAbsent(jefe, new Aviso(p, numero, false, sinEncargado, false)));
        }
        avisos.keySet().removeIf(persona -> yaAvisada(enviadas, persona, numero));
        return avisos;
    }

    /** ¿La persona ya recibió este aviso? A quien ya se le dijo que estaba vencida no se le repite. */
    private static boolean yaAvisada(List<AlertaSla> enviadas, Persona persona, int numero) {
        return enviadas.stream().filter(a -> a.getDestinatario().equals(persona.correo()))
                .mapToInt(a -> a.getTipo() == Tipo.VENCIDA ? 3 : a.getAviso() != null ? a.getAviso() : 1)
                .anyMatch(n -> n >= numero);
    }

    private boolean enviar(Persona persona, List<Aviso> avisos) {
        boolean enviado = emailService.enviarAlertaSemaforo(persona.correo(), asunto(avisos),
                EmailTemplates.alertaSemaforo(persona.nombre(), avisos, urlPublica));
        if (!enviado) return false; // queda pendiente para la próxima revisión

        transaccion.executeWithoutResult(t -> avisos.forEach(a -> {
            Pqrsf p = a.pqrsf();
            boolean vencida = SlaPolicy.evaluar(p).semaforo() == Semaforo.ROJO;
            alertaRepository.save(new AlertaSla(p.getId(), vencida ? Tipo.VENCIDA : Tipo.POR_VENCER, a.numero(), persona.correo(), p.getEstado()));
            trazaRepository.save(new TrazaPqrsf(p, p.getEstado(), p.getEstado(),
                    "Alerta automática: " + (vencida ? "se venció sin solución" : "faltan " + tiempo(p)) + ". Aviso enviado a "
                            + persona.nombre() + " (" + persona.correo() + "), " + (a.aCargo() ? "encargado." : "jefe."),
                    AUTOR));
        }));
        return true;
    }

    private static String asunto(List<Aviso> avisos) {
        if (avisos.size() > 1) return avisos.size() + " PQRSF sin solución vencidas o por vencer";
        Pqrsf p = avisos.get(0).pqrsf();
        return SlaPolicy.evaluar(p).semaforo() == Semaforo.ROJO
                ? "La " + p.getConsecutivo() + " se venció y no tiene solución"
                : "Faltan " + tiempo(p) + " para que venza la " + p.getConsecutivo();
    }

    /** Tiempo que falta (o que lleva vencida), redondeado: «10 horas», «1 hora», «25 minutos». */
    public static String tiempo(Pqrsf p) {
        SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
        long minutos = Math.abs(sla.minutosRestantes());
        if (minutos < 60) return minutos == 1 ? "1 minuto" : minutos + " minutos";
        long horas = Math.round(minutos / 60.0);
        if (sla.laboral()) return horas == 1 ? "1 hora laboral" : horas + " horas laborales";
        if (horas >= 48) return horas / 24 + " días";
        return horas == 1 ? "1 hora" : horas + " horas";
    }

    // ------------------------------------------------------------------ Estado y correos de prueba (Configuración → Alertas)

    /** Qué tan listo está el servicio: si está activo y qué falta configurar para que los avisos lleguen a quien corresponde. */
    public Map<String, Object> estado() {
        List<Usuario> activos = usuarioRepository.findByActivoTrueOrderByNombreAsc();
        List<Pqrsf> abiertas = pqrsfRepository.findAbiertas();
        Map<String, Object> estado = new LinkedHashMap<>();
        estado.put("activas", habilitadas && emailService.correoHabilitado());
        estado.put("ultimaRevision", ultimaRevision);
        estado.put("horasEncargado", horasEncargado);
        estado.put("horasJefe", horasJefe);
        estado.put("correoJefeSiau", correoJefeSiau);
        estado.put("abiertas", abiertas.size());
        estado.put("sinEncargado", abiertas.stream().filter(p -> encargado(p, activos) == null).map(Pqrsf::getConsecutivo).toList());
        estado.put("areasSinJefe", areaRepository.findAll().stream().filter(a -> Boolean.TRUE.equals(a.getActivo()))
                .filter(a -> activos.stream().noneMatch(u -> a.getJefes().contains(u.getId())))
                .map(Area::getNombre).sorted(String.CASE_INSENSITIVE_ORDER).toList());
        return estado;
    }

    /**
     * Envía a {@code correo} los avisos de una petición de ejemplo, con la misma plantilla de los reales: el primero al encargado,
     * el segundo al encargado y al jefe, y el de vencida al encargado. No toca ninguna PQRSF. Devuelve cuántos correos salieron.
     */
    public int enviarPrueba(String correo) {
        return enviarPrueba(correo, "PQRSF-EJEMPLO", "Encargado De Ejemplo");
    }

    private synchronized int enviarPrueba(String correo, String consecutivo, String nombreEncargado) {
        if (!emailService.correoHabilitado()) throw new IllegalArgumentException("El correo del sistema está desactivado.");
        Persona encargado = new Persona(correo, nombreEncargado);
        Persona jefe = new Persona(correo, "Jefe De Ejemplo");
        List<Map.Entry<Persona, Aviso>> pruebas = List.of(
                Map.entry(encargado, new Aviso(ejemplo(horasEncargado * 60, consecutivo, nombreEncargado), 1, true, false, false)),
                Map.entry(encargado, new Aviso(ejemplo(horasJefe * 60, consecutivo, nombreEncargado), 2, true, false, true)),
                Map.entry(jefe, new Aviso(ejemplo(horasJefe * 60, consecutivo, nombreEncargado), 2, false, false, false)),
                Map.entry(encargado, new Aviso(ejemplo(-60, consecutivo, nombreEncargado), 3, true, false, true)));

        int enviados = 0;
        for (Map.Entry<Persona, Aviso> prueba : pruebas) {
            List<Aviso> avisos = List.of(prueba.getValue());
            String asunto = "[PRUEBA " + (enviados + 1) + "/" + pruebas.size() + "] " + asunto(avisos);
            if (enviados > 0) pausar(); // espaciados: una ráfaga de correos parecidos va más fácil a spam
            if (!emailService.enviarAlertaSemaforo(correo, asunto, EmailTemplates.alertaSemaforo(prueba.getKey().nombre(), avisos, urlPublica))) break;
            enviados++;
        }
        log.info("Alertas del semáforo: {} de {} correos de prueba enviados a {}.", enviados, pruebas.size(), correo);
        return enviados;
    }

    private static void pausar() {
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Prueba sin entrar al panel: si aparece {@code backend/prueba-alertas.txt}, se envían los correos de ejemplo. Primera línea:
     * el correo que los recibe; opcionales, segunda: el consecutivo; tercera: el nombre del encargado.
     * El archivo se borra antes de enviar, así que cada uno se atiende una sola vez.
     */
    @Scheduled(initialDelay = 5000, fixedDelay = 15000)
    public void pruebaPorArchivo() {
        Path archivo = Path.of("prueba-alertas.txt");
        if (!Files.exists(archivo)) return;
        try {
            List<String> lineas = Files.readString(archivo).lines().map(String::trim).filter(l -> !l.isEmpty()).toList();
            Files.delete(archivo);
            if (lineas.isEmpty()) return;
            enviarPrueba(lineas.get(0), lineas.size() > 1 ? lineas.get(1) : "PQRSF-EJEMPLO",
                    lineas.size() > 2 ? lineas.get(2) : "Encargado De Ejemplo");
        } catch (IOException | RuntimeException e) {
            log.error("No se pudieron enviar los correos de prueba de las alertas: {}", e.getMessage());
        }
    }

    /** Petición de ejemplo (no se guarda) a la que le faltan esos minutos para vencer. */
    private static Pqrsf ejemplo(long minutosRestantes, String consecutivo, String nombreEncargado) {
        Pqrsf p = new Pqrsf();
        p.setConsecutivo(consecutivo);
        p.setPacPrimerNombre("Paciente");
        p.setPacPrimerApellido("De Ejemplo");
        p.setFamPrimerNombre("Familiar");
        p.setFamPrimerApellido("De Ejemplo");
        p.setTipoSolicitud("(P) Petición");
        p.setEstado("radicado");
        p.setSede("Sede de ejemplo");
        p.setArea("Área de ejemplo");
        p.setResponsableAsignado(nombreEncargado);
        // En horas corridas, para que el ejemplo diga siempre el mismo tiempo sin importar cuándo se envíe
        long plazo = SlaPolicy.riesgoPara(p.getTipoSolicitud()).getPlazoHoras();
        p.fijarReglas(new SlaPolicy.Reglas(plazo, SlaPolicy.getUmbralAlerta(), null));
        p.setFechaRadicacion(LocalDateTime.now().plusMinutes(minutosRestantes).minusHours(plazo));
        return p;
    }

    /** El encargado se guarda por nombre: se busca el usuario activo con ese nombre. */
    private static Persona encargado(Pqrsf p, List<Usuario> activos) {
        return activos.stream().filter(u -> u.getNombre().equalsIgnoreCase(p.getResponsableAsignado()))
                .findFirst().map(AlertasSemaforoService::persona).orElse(null);
    }

    /** Jefes activos del área; si son varios, los de la sede de la solicitud (o los que no tienen sede). Si ninguno es de la sede, todos. */
    private static List<Persona> jefes(Pqrsf p, Map<String, Area> areas, List<Usuario> activos) {
        Area area = p.getArea() == null ? null : areas.get(minusculas(p.getArea()));
        if (area == null) return List.of();
        List<Usuario> todos = activos.stream().filter(u -> area.getJefes().contains(u.getId())).toList();
        List<Usuario> deLaSede = todos.stream().filter(u -> p.getSede() == null || u.getSedes().isEmpty()
                || u.getSedes().stream().anyMatch(p.getSede()::equalsIgnoreCase)).toList();
        return (deLaSede.isEmpty() ? todos : deLaSede).stream().map(AlertasSemaforoService::persona).toList();
    }

    private static Persona persona(Usuario u) {
        return new Persona(minusculas(u.getCorreo()), u.getNombre());
    }

    private static String minusculas(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
