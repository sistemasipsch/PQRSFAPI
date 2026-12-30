package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.Area;
import co.clinicalhouse.pqrsf.model.Cargo;
import co.clinicalhouse.pqrsf.model.ConfigSla;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Sede;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.AreaRepository;
import co.clinicalhouse.pqrsf.repository.CargoRepository;
import co.clinicalhouse.pqrsf.repository.ConfigSlaRepository;
import co.clinicalhouse.pqrsf.repository.EncuestaSatisfaccionRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.repository.SedeRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.sla.Jornada;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import co.clinicalhouse.pqrsf.sla.SlaPolicy.NivelRiesgo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Catálogos y parámetros editables desde el panel: tiempos de respuesta (SLA), áreas y cargos. */
@Service
public class ConfiguracionService {

    private static final String CLAVE_UMBRAL = "UMBRAL";
    private static final String SUFIJO_LABORAL = "_LABORAL";       // SIMPLE_LABORAL… = 1 si cuenta horas laborales
    private static final String CLAVE_DIAS = "JORNADA_DIAS";        // 12345 = lunes a viernes
    /** Inicio y fin de cada jornada (mañana y tarde), en minutos desde las 00:00. */
    private static final List<String> CLAVES_INICIO = List.of("JORNADA_INICIO", "JORNADA_INICIO_2");
    private static final List<String> CLAVES_FIN = List.of("JORNADA_FIN", "JORNADA_FIN_2");
    private static final long MAX_HORAS = 24L * 90; // 90 días

    /** Sedes con las que arranca el catálogo (las que ya usaba la encuesta de satisfacción). */
    private static final List<String> SEDES_INICIALES = List.of(
            "Av 0 IPS Clinical House", "Atención Domiciliaria", "Sede Principal Quinta Velez",
            "Sede PAMI San Rafael", "Sede Caobos 2");

    private static final List<String> AREAS_INICIALES = List.of(
            "Urgencias", "Hospitalización", "Consulta externa", "Cirugía", "Laboratorio clínico",
            "Imágenes diagnósticas", "Farmacia", "Facturación", "Admisiones", "SIAU");

    private final ConfigSlaRepository slaRepository;
    private final AreaRepository areaRepository;
    private final CargoRepository cargoRepository;
    private final UsuarioRepository usuarioRepository;
    private final PqrsfRepository pqrsfRepository;
    private final AuditoriaService auditoriaService;
    private final co.clinicalhouse.pqrsf.security.PermisoService permisoService;
    private final SedeRepository sedeRepository;
    private final ReintegroRepository reintegroRepository;
    private final EncuestaSatisfaccionRepository encuestaRepository;
    private final co.clinicalhouse.pqrsf.repository.ModalFormularioRepository modalRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private co.clinicalhouse.pqrsf.repository.SalidaRepository salidaRepository;
    @org.springframework.beans.factory.annotation.Autowired
    private co.clinicalhouse.pqrsf.repository.TutelaRepository tutelaRepository;

    public ConfiguracionService(ConfigSlaRepository slaRepository, AreaRepository areaRepository,
                                CargoRepository cargoRepository, UsuarioRepository usuarioRepository,
                                PqrsfRepository pqrsfRepository, AuditoriaService auditoriaService,
                                co.clinicalhouse.pqrsf.security.PermisoService permisoService,
                                SedeRepository sedeRepository, ReintegroRepository reintegroRepository,
                                EncuestaSatisfaccionRepository encuestaRepository,
                                co.clinicalhouse.pqrsf.repository.ModalFormularioRepository modalRepository) {
        this.modalRepository = modalRepository;
        this.permisoService = permisoService;
        this.sedeRepository = sedeRepository;
        this.reintegroRepository = reintegroRepository;
        this.encuestaRepository = encuestaRepository;
        this.slaRepository = slaRepository;
        this.areaRepository = areaRepository;
        this.cargoRepository = cargoRepository;
        this.usuarioRepository = usuarioRepository;
        this.pqrsfRepository = pqrsfRepository;
        this.auditoriaService = auditoriaService;
    }

    /** Arranque: siembra catálogos vacíos y aplica los tiempos de respuesta guardados. */
    @Transactional
    public void inicializar() {
        if (areaRepository.count() == 0) {
            AREAS_INICIALES.forEach(n -> areaRepository.save(new Area(n, null)));
        }
        if (cargoRepository.count() == 0) {
            // Se parte de los cargos que ya tienen los usuarios existentes
            usuarioRepository.findAll().stream()
                    .map(Usuario::getCargo)
                    .filter(Objects::nonNull).map(String::trim).filter(c -> !c.isEmpty())
                    .distinct()
                    .forEach(c -> cargoRepository.save(new Cargo(c, null)));
            if (cargoRepository.findByNombreIgnoreCase("Funcionario SIAU").isEmpty()) {
                cargoRepository.save(new Cargo("Funcionario SIAU", null));
            }
        }
        if (sedeRepository.count() == 0) {
            SEDES_INICIALES.forEach(n -> sedeRepository.save(new Sede(n, null)));
            // Primera vez con sedes: nadie pierde lo que veía hasta que el Super Admin asigne sedes y ajuste permisos
            permisoService.otorgarATodosLosRoles(co.clinicalhouse.pqrsf.security.Permiso.VER_TODAS_SEDES);
        }
        vincularAreasASedes();
        aplicarSla();
    }

    /**
     * Primera vez con áreas por sede (ninguna área tiene sedes): cada área queda en todas las sedes, para que
     * todo siga funcionando igual hasta que el Super Admin deje cada área solo en las sedes que le corresponden.
     */
    private void vincularAreasASedes() {
        List<Area> areas = areaRepository.findAll();
        List<String> todas = sedeRepository.findAllByOrderByNombreAsc().stream().map(Sede::getNombre).toList();
        if (todas.isEmpty() || areas.stream().anyMatch(a -> !a.getSedes().isEmpty())) return;
        areas.forEach(a -> { a.setSedes(todas); areaRepository.save(a); });
    }

    // =====================================================================
    // TIEMPOS DE RESPUESTA (SLA)
    // =====================================================================

    private void aplicarSla() {
        Map<NivelRiesgo, Long> plazos = new EnumMap<>(NivelRiesgo.class);
        Set<NivelRiesgo> laborales = EnumSet.noneOf(NivelRiesgo.class);
        for (NivelRiesgo n : NivelRiesgo.values()) {
            if (Long.valueOf(1).equals(valorGuardado(n.name() + SUFIJO_LABORAL))) laborales.add(n);
        }
        Double umbral = null;
        for (ConfigSla c : slaRepository.findAll()) {
            if (CLAVE_UMBRAL.equals(c.getClave())) {
                umbral = c.getValor() / 100.0;
            } else {
                try {
                    plazos.put(NivelRiesgo.valueOf(c.getClave()), c.getValor());
                } catch (IllegalArgumentException ignorado) {
                    // no es un plazo (horas laborales o jornada)
                }
            }
        }
        SlaPolicy.configurar(plazos, umbral, laborales, jornadaGuardada());
    }

    private Jornada jornadaGuardada() {
        Long dias = valorGuardado(CLAVE_DIAS);
        List<Jornada.Tramo> tramos = new ArrayList<>();
        for (int i = 0; i < CLAVES_INICIO.size(); i++) {
            Long inicio = valorGuardado(CLAVES_INICIO.get(i)), fin = valorGuardado(CLAVES_FIN.get(i));
            if (inicio != null && fin != null) {
                tramos.add(new Jornada.Tramo(LocalTime.ofSecondOfDay(inicio * 60), LocalTime.ofSecondOfDay(fin * 60)));
            }
        }
        return dias == null || tramos.isEmpty() ? Jornada.PREDETERMINADA : new Jornada(Jornada.diasDe(String.valueOf(dias)), tramos);
    }

    /**
     * Las PQRSF que aún no tienen guardadas sus reglas (radicadas antes de esta función) quedan con las que rigen en este
     * momento, para que el cambio que se va a guardar no las altere.
     */
    private void fijarReglasDeLasExistentes() {
        for (String tipo : pqrsfRepository.findTiposSinReglas()) {
            SlaPolicy.Reglas r = SlaPolicy.vigentes(SlaPolicy.riesgoPara(tipo));
            pqrsfRepository.fijarReglas(tipo, r.plazoHoras(), r.umbral(), r.jornada() == null ? null : r.jornada().codigo());
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> obtenerSla() {
        List<Map<String, Object>> niveles = new ArrayList<>();
        for (NivelRiesgo n : NivelRiesgo.values()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("nivel", n.name());
            m.put("etiqueta", n.getEtiqueta());
            m.put("plazoHoras", n.getPlazoHoras());
            m.put("plazoPredeterminadoHoras", n.getPlazoPredeterminadoHoras());
            m.put("laborales", SlaPolicy.esLaboral(n));
            niveles.add(m);
        }
        ConfigSla ultima = slaRepository.findAll().stream()
                .filter(c -> c.getActualizadoEl() != null)
                .max((a, b) -> a.getActualizadoEl().compareTo(b.getActualizadoEl()))
                .orElse(null);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("niveles", niveles);
        r.put("umbralAlertaPorcentaje", Math.round(SlaPolicy.getUmbralAlerta() * 100));
        Jornada j = SlaPolicy.getJornada();
        r.put("jornada", Map.of("dias", j.dias().stream().map(DayOfWeek::getValue).sorted().toList(),
                "tramos", j.tramos().stream().map(t -> Map.of("inicio", t.inicio().toString(), "fin", t.fin().toString())).toList()));
        r.put("actualizadoPor", ultima != null ? ultima.getActualizadoPor() : null);
        r.put("actualizadoEl", ultima != null ? ultima.getActualizadoEl() : null);
        return r;
    }

    /** Los cambios solo aplican a las PQRSF que se radiquen después. {@code laborales} y {@code jornada} null = no se cambian. */
    @Transactional
    public Map<String, Object> guardarSla(Map<String, Long> plazosHoras, Long umbralPorcentaje, Map<String, Boolean> laborales,
                                          Jornada jornada, String usuario, String ip) {
        fijarReglasDeLasExistentes();
        CambiosAuditoria detalle = new CambiosAuditoria();
        for (NivelRiesgo n : NivelRiesgo.values()) {
            Long horas = plazosHoras == null ? null : plazosHoras.get(n.name());
            if (horas == null) continue;
            if (horas < 1 || horas > MAX_HORAS) {
                throw new IllegalArgumentException("El plazo de " + n.getEtiqueta().toLowerCase()
                        + " debe estar entre 1 y " + MAX_HORAS + " horas.");
            }
            detalle.cambio(n.getEtiqueta() + " (horas)", valorGuardado(n.name()), horas);
            guardarClave(n.name(), horas, usuario);
        }
        if (umbralPorcentaje != null) {
            if (umbralPorcentaje < 10 || umbralPorcentaje > 95) {
                throw new IllegalArgumentException("El umbral de alerta debe estar entre 10% y 95%.");
            }
            detalle.cambio("Umbral de alerta (%)", valorGuardado(CLAVE_UMBRAL), umbralPorcentaje);
            guardarClave(CLAVE_UMBRAL, umbralPorcentaje, usuario);
        }
        for (NivelRiesgo n : NivelRiesgo.values()) {
            Boolean laboral = laborales == null ? null : laborales.get(n.name());
            if (laboral == null) continue;
            detalle.cambio(n.getEtiqueta() + " (tipo de horas)", SlaPolicy.esLaboral(n) ? "Laborales" : "Corridas", laboral ? "Laborales" : "Corridas");
            guardarClave(n.name() + SUFIJO_LABORAL, laboral ? 1L : 0L, usuario);
        }
        if (jornada != null) {
            detalle.cambio("Horario laboral", describir(SlaPolicy.getJornada()), describir(jornada));
            guardarClave(CLAVE_DIAS, Long.valueOf(jornada.numerosDias()), usuario);
            for (int i = 0; i < jornada.tramos().size(); i++) {
                guardarClave(CLAVES_INICIO.get(i), jornada.tramos().get(i).inicio().toSecondOfDay() / 60L, usuario);
                guardarClave(CLAVES_FIN.get(i), jornada.tramos().get(i).fin().toSecondOfDay() / 60L, usuario);
            }
        }

        aplicarSla();
        auditoriaService.registrar("SISTEMA", "SLA", "CONFIGURACION_TIEMPOS", usuario, ip, null, detalle.json());
        return obtenerSla();
    }

    /** «lunes, martes · 08:00 a 12:00 y 14:00 a 18:00» (auditoría). */
    private static String describir(Jornada j) {
        return j.dias().stream().sorted()
                .map(d -> d.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.of("es", "CO")))
                .collect(java.util.stream.Collectors.joining(", ")) + " · "
                + j.tramos().stream().map(t -> t.inicio() + " a " + t.fin()).collect(java.util.stream.Collectors.joining(" y "));
    }

    /** Valor configurado antes del cambio (null si nunca se había configurado). */
    private Long valorGuardado(String clave) {
        return slaRepository.findById(clave).map(ConfigSla::getValor).orElse(null);
    }

    private void guardarClave(String clave, Long valor, String usuario) {
        ConfigSla c = slaRepository.findById(clave).orElseGet(() -> new ConfigSla(clave, valor));
        c.setValor(valor);
        c.setActualizadoPor(usuario);
        c.setActualizadoEl(LocalDateTime.now());
        slaRepository.save(c);
    }

    // =====================================================================
    // ÁREAS
    // =====================================================================

    @Transactional(readOnly = true)
    public List<Area> listarAreas() {
        return areaRepository.findAllByOrderByNombreAsc();
    }

    /** Activa o desactiva sin cambiar lo demás. */
    @Transactional
    public Area cambiarEstadoArea(Long id, boolean activo, String usuario, String ip) {
        Area x = areaRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Área no encontrada."));
        return guardarArea(id, x.getNombre(), x.getDescripcion(), activo, null, null, usuario, ip);
    }

    @Transactional
    public Area guardarArea(Long id, String nombre, String descripcion, Boolean activo, List<String> sedes,
                            List<Long> jefes, String usuario, String ip) {
        String limpio = validarNombre(nombre, "área");
        areaRepository.findByNombreIgnoreCase(limpio)
                .filter(a -> !a.getId().equals(id))
                .ifPresent(a -> { throw new IllegalArgumentException("Ya existe un área llamada «" + a.getNombre() + "»."); });

        Area area = id == null ? new Area() : areaRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Área no encontrada."));
        String anterior = area.getNombre();
        String antesDescripcion = area.getDescripcion();
        Boolean antesActivo = id == null ? null : area.getActivo();
        String antesSedes = String.join(", ", area.getSedes());
        if (sedes != null) area.setSedes(sedesDeArea(area, sedes)); // null = no se cambian
        if (area.getSedes().isEmpty()) {
            throw new IllegalArgumentException("Elija al menos una sede para el área.");
        }
        String antesJefes = nombresDe(area.getJefes());
        if (jefes != null) area.setJefes(jefesDeArea(area, jefes)); // null = no se cambian
        area.setNombre(limpio);
        area.setDescripcion(descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null);
        if (activo != null) area.setActivo(activo);
        Area guardada = areaRepository.save(area);

        // Al renombrar se actualiza en usuarios y solicitudes para no dejar valores huérfanos
        if (anterior != null && !anterior.equals(limpio)) {
            usuarioRepository.findAll().stream().filter(u -> anterior.equalsIgnoreCase(u.getArea()))
                    .forEach(u -> { u.setArea(limpio); usuarioRepository.save(u); });
            pqrsfRepository.findByAreaIgnoreCase(anterior)
                    .forEach(p -> { p.setArea(limpio); pqrsfRepository.save(p); });
        }

        auditoriaService.registrar("SISTEMA", "AREA-" + guardada.getId(), id == null ? "CREACION_AREA" : "EDICION_AREA",
                usuario, ip, null, new CambiosAuditoria()
                        .dato("area", limpio)
                        .cambio("Nombre", anterior, limpio)
                        .cambio("Descripción", antesDescripcion, guardada.getDescripcion())
                        .cambio("Sedes", antesSedes, String.join(", ", guardada.getSedes()))
                        .cambio("Jefes del área", antesJefes, nombresDe(guardada.getJefes()))
                        .cambio("Estado", estado(antesActivo), estado(guardada.getActivo()))
                        .json());
        return guardada;
    }

    /** Valida las sedes de un área: existentes y activas (las que ya tenía se conservan aunque estén inactivas). */
    private List<String> sedesDeArea(Area area, List<String> sedes) {
        return sedes.stream().filter(x -> x != null && !x.isBlank())
                .map(x -> area.getSedes().stream().filter(x.trim()::equalsIgnoreCase).findFirst()
                        .orElseGet(() -> validarSede(x)))
                .distinct().toList();
    }

    /** Valida los jefes de un área: usuarios existentes y activos (los que ya tenía se conservan aunque estén inactivos). */
    private List<Long> jefesDeArea(Area area, List<Long> jefes) {
        List<Long> ids = jefes.stream().filter(Objects::nonNull).distinct().toList();
        for (Long id : ids) {
            boolean valido = area.getJefes().contains(id) || usuarioRepository.findById(id)
                    .filter(u -> Boolean.TRUE.equals(u.getActivo())).isPresent();
            if (!valido) throw new IllegalArgumentException("El jefe del área debe ser un usuario activo.");
        }
        return ids;
    }

    private String nombresDe(java.util.Collection<Long> idsUsuarios) {
        return usuarioRepository.findAllById(idsUsuarios).stream().map(Usuario::getNombre).sorted()
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /** Al eliminar un usuario deja de ser jefe de sus áreas. */
    @Transactional
    public void quitarJefe(Long usuarioId) {
        areaRepository.findAll().stream().filter(a -> a.getJefes().contains(usuarioId)).forEach(a -> {
            a.getJefes().remove(usuarioId);
            areaRepository.save(a);
        });
    }

    @Transactional
    public void eliminarArea(Long id, String usuario, String ip) {
        Area area = areaRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Área no encontrada."));
        long enUsuarios = usuarioRepository.findAll().stream().filter(u -> area.getNombre().equalsIgnoreCase(u.getArea())).count();
        List<Pqrsf> enPqrsf = pqrsfRepository.findByAreaIgnoreCase(area.getNombre());
        if (enUsuarios > 0 || !enPqrsf.isEmpty()) {
            throw new IllegalArgumentException("El área «" + area.getNombre() + "» está en uso (" + enUsuarios + " usuario(s), "
                    + enPqrsf.size() + " solicitud(es)). Desactívela en lugar de eliminarla.");
        }
        areaRepository.delete(area);
        auditoriaService.registrar("SISTEMA", "AREA-" + id, "ELIMINACION_AREA", usuario, ip, null,
                "{\"area\":\"" + area.getNombre().replace("\"", "'") + "\"}");
    }

    // =====================================================================
    // SEDES
    // =====================================================================

    @Transactional(readOnly = true)
    public List<Sede> listarSedes() {
        return sedeRepository.findAllByOrderByNombreAsc();
    }

    /** Nombres de las sedes activas (lista de los formularios públicos). */
    @Transactional(readOnly = true)
    public List<String> sedesActivas() {
        return sedeRepository.findAllByOrderByNombreAsc().stream()
                .filter(x -> Boolean.TRUE.equals(x.getActivo())).map(Sede::getNombre).toList();
    }

    /** Activa o desactiva sin cambiar lo demás. */
    @Transactional
    public Sede cambiarEstadoSede(Long id, boolean activo, String usuario, String ip) {
        Sede x = sedeRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Sede no encontrada."));
        return guardarSede(id, x.getNombre(), x.getDescripcion(), activo, usuario, ip);
    }

    @Transactional
    public Sede guardarSede(Long id, String nombre, String descripcion, Boolean activo, String usuario, String ip) {
        String limpio = validarNombre(nombre, "sede");
        sedeRepository.findByNombreIgnoreCase(limpio)
                .filter(x -> !x.getId().equals(id))
                .ifPresent(x -> { throw new IllegalArgumentException("Ya existe una sede llamada «" + x.getNombre() + "»."); });

        Sede sede = id == null ? new Sede() : sedeRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Sede no encontrada."));
        String anterior = sede.getNombre();
        String antesDescripcion = sede.getDescripcion();
        Boolean antesActivo = id == null ? null : sede.getActivo();
        sede.setNombre(limpio);
        sede.setDescripcion(descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null);
        if (activo != null) sede.setActivo(activo);
        Sede guardada = sedeRepository.save(sede);

        // Al renombrar se actualiza en usuarios, PQRSF, reintegros y encuestas para no dejar valores huérfanos
        if (anterior != null && !anterior.equals(limpio)) {
            usuarioRepository.findAll().stream()
                    .filter(u -> u.getSedes().stream().anyMatch(anterior::equalsIgnoreCase))
                    .forEach(u -> {
                        u.setSedes(u.getSedes().stream().map(x -> x.equalsIgnoreCase(anterior) ? limpio : x).toList());
                        usuarioRepository.save(u);
                    });
            areaRepository.findAll().stream().filter(a -> a.estaEn(anterior)).forEach(a -> {
                a.setSedes(a.getSedes().stream().map(x -> x.equalsIgnoreCase(anterior) ? limpio : x).toList());
                areaRepository.save(a);
            });
            areaRepository.flush();
            pqrsfRepository.renombrarSede(anterior, limpio);
            reintegroRepository.renombrarSede(anterior, limpio);
            encuestaRepository.renombrarSede(anterior, limpio);
            modalRepository.renombrarSede(anterior, limpio);
            salidaRepository.renombrarSede(anterior, limpio);
            tutelaRepository.renombrarSede(anterior, limpio);
        }

        auditoriaService.registrar("SISTEMA", "SEDE-" + guardada.getId(), id == null ? "CREACION_SEDE" : "EDICION_SEDE",
                usuario, ip, null, new CambiosAuditoria()
                        .dato("sede", limpio)
                        .cambio("Nombre", anterior, limpio)
                        .cambio("Descripción", antesDescripcion, guardada.getDescripcion())
                        .cambio("Estado", estado(antesActivo), estado(guardada.getActivo()))
                        .json());
        return guardada;
    }

    @Transactional
    public void eliminarSede(Long id, String usuario, String ip) {
        Sede sede = sedeRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Sede no encontrada."));
        String n = sede.getNombre();
        long enUsuarios = usuarioRepository.findAll().stream().filter(u -> u.getSedes().stream().anyMatch(n::equalsIgnoreCase)).count();
        long enSolicitudes = pqrsfRepository.countBySedeIgnoreCase(n) + reintegroRepository.countBySedeIgnoreCase(n)
                + encuestaRepository.countBySedeIgnoreCase(n) + salidaRepository.countBySedeIgnoreCase(n)
                + tutelaRepository.countBySedeIgnoreCase(n);
        if (enUsuarios > 0 || enSolicitudes > 0) {
            throw new IllegalArgumentException("La sede «" + n + "» está en uso (" + enUsuarios + " usuario(s), "
                    + enSolicitudes + " solicitud(es) o encuesta(s)). Desactívela en lugar de eliminarla.");
        }
        long enModales = modalRepository.countBySedeIgnoreCase(n);
        if (enModales > 0) {
            throw new IllegalArgumentException("La sede «" + n + "» tiene " + enModales + " modal(es). Elimínelos o páselos a otra sede primero.");
        }
        List<Area> suyas = areaRepository.findAll().stream().filter(a -> a.estaEn(n)).toList();
        List<String> soloAqui = suyas.stream().filter(a -> a.getSedes().size() == 1).map(Area::getNombre).toList();
        if (!soloAqui.isEmpty()) {
            throw new IllegalArgumentException("La sede «" + n + "» es la única de estas áreas: " + String.join(", ", soloAqui)
                    + ". Asígneles otra sede o elimínelas primero.");
        }
        suyas.forEach(a -> {
            a.setSedes(a.getSedes().stream().filter(x -> !x.equalsIgnoreCase(n)).toList());
            areaRepository.save(a);
        });
        sedeRepository.delete(sede);
        auditoriaService.registrar("SISTEMA", "SEDE-" + id, "ELIMINACION_SEDE", usuario, ip, null,
                new CambiosAuditoria().dato("sede", n).json());
    }

    /** Sedes de un área (vacío si no existe: el guardado responde que no se encontró). */
    @Transactional(readOnly = true)
    public List<String> sedesDeArea(Long id) {
        return areaRepository.findById(id).map(a -> List.copyOf(a.getSedes())).orElse(List.of());
    }

    @Transactional(readOnly = true)
    public List<String> nombreDeSede(Long id) {
        return sedeRepository.findById(id).map(x -> List.of(x.getNombre())).orElse(List.of());
    }

    /** Verifica que la sede exista y esté activa; vacío → null («Sin sede»). */
    @Transactional(readOnly = true)
    public String validarSede(String sede) {
        if (sede == null || sede.isBlank()) return null;
        return sedeRepository.findByNombreIgnoreCase(sede.trim())
                .filter(x -> Boolean.TRUE.equals(x.getActivo()))
                .map(Sede::getNombre)
                .orElseThrow(() -> new IllegalArgumentException("La sede «" + sede + "» no existe o está inactiva."));
    }

    /** Sedes de un usuario: todas deben existir y estar activas; sin repetir. */
    @Transactional(readOnly = true)
    public List<String> validarSedes(List<String> sedes) {
        if (sedes == null) return List.of();
        return sedes.stream().filter(x -> x != null && !x.isBlank()).map(this::validarSede).distinct().toList();
    }

    // =====================================================================
    // CARGOS
    // =====================================================================

    @Transactional(readOnly = true)
    public List<Cargo> listarCargos() {
        return cargoRepository.findAllByOrderByNombreAsc();
    }

    /** Activa o desactiva sin cambiar lo demás. */
    @Transactional
    public Cargo cambiarEstadoCargo(Long id, boolean activo, String usuario, String ip) {
        Cargo x = cargoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Cargo no encontrado."));
        return guardarCargo(id, x.getNombre(), x.getDescripcion(), activo, usuario, ip);
    }

    @Transactional
    public Cargo guardarCargo(Long id, String nombre, String descripcion, Boolean activo, String usuario, String ip) {
        String limpio = validarNombre(nombre, "cargo");
        cargoRepository.findByNombreIgnoreCase(limpio)
                .filter(c -> !c.getId().equals(id))
                .ifPresent(c -> { throw new IllegalArgumentException("Ya existe un cargo llamado «" + c.getNombre() + "»."); });

        Cargo cargo = id == null ? new Cargo() : cargoRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Cargo no encontrado."));
        String anterior = cargo.getNombre();
        String antesDescripcion = cargo.getDescripcion();
        Boolean antesActivo = id == null ? null : cargo.getActivo();
        cargo.setNombre(limpio);
        cargo.setDescripcion(descripcion != null && !descripcion.isBlank() ? descripcion.trim() : null);
        if (activo != null) cargo.setActivo(activo);
        Cargo guardado = cargoRepository.save(cargo);

        if (anterior != null && !anterior.equals(limpio)) {
            usuarioRepository.findAll().stream().filter(u -> anterior.equalsIgnoreCase(u.getCargo()))
                    .forEach(u -> { u.setCargo(limpio); usuarioRepository.save(u); });
        }

        auditoriaService.registrar("SISTEMA", "CARGO-" + guardado.getId(), id == null ? "CREACION_CARGO" : "EDICION_CARGO",
                usuario, ip, null, new CambiosAuditoria()
                        .dato("cargo", limpio)
                        .cambio("Nombre", anterior, limpio)
                        .cambio("Descripción", antesDescripcion, guardado.getDescripcion())
                        .cambio("Estado", estado(antesActivo), estado(guardado.getActivo()))
                        .json());
        return guardado;
    }

    private static String estado(Boolean activo) {
        return activo == null ? null : (activo ? "Activo" : "Inactivo");
    }

    @Transactional
    public void eliminarCargo(Long id, String usuario, String ip) {
        Cargo cargo = cargoRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Cargo no encontrado."));
        long enUso = usuarioRepository.findAll().stream().filter(u -> cargo.getNombre().equalsIgnoreCase(u.getCargo())).count();
        if (enUso > 0) {
            throw new IllegalArgumentException("El cargo «" + cargo.getNombre() + "» lo tienen " + enUso
                    + " usuario(s). Cámbieles el cargo o desactívelo en lugar de eliminarlo.");
        }
        cargoRepository.delete(cargo);
        auditoriaService.registrar("SISTEMA", "CARGO-" + id, "ELIMINACION_CARGO", usuario, ip, null,
                "{\"cargo\":\"" + cargo.getNombre().replace("\"", "'") + "\"}");
    }

    /** Verifica que el valor exista en el catálogo de áreas (activa). Null/vacío = sin área. */
    @Transactional(readOnly = true)
    public String validarArea(String area) {
        if (area == null || area.isBlank()) return null;
        return areaRepository.findByNombreIgnoreCase(area.trim())
                .filter(a -> Boolean.TRUE.equals(a.getActivo()))
                .map(Area::getNombre)
                .orElseThrow(() -> new IllegalArgumentException("El área «" + area + "» no existe o está inactiva."));
    }

    /** Como {@link #validarArea}, y además el área debe existir en alguna de las sedes (sin sedes = no se restringe). */
    @Transactional(readOnly = true)
    public String validarAreaEnSedes(String area, List<String> sedes) {
        String nombre = validarArea(area);
        List<String> donde = sedes == null ? List.of() : sedes.stream().filter(x -> x != null && !x.isBlank()).toList();
        if (nombre == null || donde.isEmpty()) return nombre;
        if (!areaEnSedes(nombre, donde)) {
            throw new IllegalArgumentException("El área «" + nombre + "» no pertenece a "
                    + (donde.size() == 1 ? "la sede «" + donde.get(0) + "»." : "las sedes elegidas."));
        }
        return nombre;
    }

    /** ¿El área (activa o no) existe en alguna de las sedes? */
    @Transactional(readOnly = true)
    public boolean areaEnSedes(String area, List<String> sedes) {
        return areaRepository.findByNombreIgnoreCase(area.trim())
                .map(a -> sedes.stream().anyMatch(a::estaEn)).orElse(false);
    }

    /** Verifica que el valor exista en el catálogo de cargos (activo). */
    @Transactional(readOnly = true)
    public String validarCargo(String cargo) {
        if (cargo == null || cargo.isBlank()) return null;
        return cargoRepository.findByNombreIgnoreCase(cargo.trim())
                .filter(c -> Boolean.TRUE.equals(c.getActivo()))
                .map(Cargo::getNombre)
                .orElseThrow(() -> new IllegalArgumentException("El cargo «" + cargo + "» no existe o está inactivo."));
    }

    private static String validarNombre(String nombre, String que) {
        String limpio = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (limpio.length() < 2 || limpio.length() > 100) {
            throw new IllegalArgumentException("El nombre " + ("cargo".equals(que) ? "del cargo" : "de la " + que) + " debe tener entre 2 y 100 caracteres.");
        }
        return limpio;
    }
}
