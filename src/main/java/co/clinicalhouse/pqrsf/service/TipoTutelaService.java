package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.repository.TipoTutelaRepository;
import co.clinicalhouse.pqrsf.repository.TutelaRepository;
import co.clinicalhouse.pqrsf.security.PermisoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static co.clinicalhouse.pqrsf.model.TipoTutela.DIAS_HABILES;
import static co.clinicalhouse.pqrsf.model.TipoTutela.ENTE_CONTROL;
import static co.clinicalhouse.pqrsf.model.TipoTutela.HORAS;
import static co.clinicalhouse.pqrsf.model.TipoTutela.TUTELA;

/** Catálogo de tipos de tutela y de requerimientos de entes de control: nombre, cómo se reconocen en el correo y su término. */
@Service
public class TipoTutelaService {

    private static final int MAX_PLAZO_HORAS = 24 * 90;
    private static final int MAX_PLAZO_DIAS = 90;

    /**
     * Con lo que arranca el catálogo. Los términos son un punto de partida: el que fije el auto o el oficio siempre manda.
     * Con norma: impugnación, 3 días (Decreto 2591 de 1991, art. 31); cumplimiento del fallo, 48 horas (arts. 27 y 29); informe al juez,
     * de 1 a 3 días (art. 19: se toma el menor); requerimientos entre autoridades, 10 días (Ley 1755 de 2015, art. 30: se toma uno más corto).
     * Los demás son prudentes y los debe confirmar jurídica.
     */
    private static final List<TipoTutela> INICIALES = List.of(
            new TipoTutela("Incidente de desacato", TUTELA, "El juez revisa si se incumplió un fallo de tutela.",
                    "desacato, incidente de desacato, apertura de incidente, requerimiento previo al desacato", 24, HORAS, 10),
            new TipoTutela("Medida provisional", TUTELA, "Orden que se cumple de inmediato, antes del fallo.",
                    "con medida provisional, notifica medida provisional, decreta medida provisional, decreta la medida provisional, concede medida provisional, concede la medida provisional", 24, HORAS, 20),
            new TipoTutela("Impugnación", TUTELA, "Se apeló el fallo y pasa a segunda instancia.",
                    "impugnación, impugna, concede impugnación, concede la impugnación, escrito de impugnación, segunda instancia", 3, DIAS_HABILES, 30),
            new TipoTutela("Fallo de tutela", TUTELA, "Sentencia: se cumple en el término que ordena.",
                    "fallo, sentencia, fallo de tutela, sentencia de tutela, notificación de fallo, notificación fallo", 48, HORAS, 40),
            new TipoTutela("Vinculación", TUTELA, "El juez vincula a la IPS a una tutela contra otra entidad.",
                    "vinculación, vincula, auto de vinculación, vinculación a la acción de tutela", 1, DIAS_HABILES, 50),
            new TipoTutela("Requerimiento del juez", TUTELA, "El juez pide información o documentos dentro de una tutela.",
                    "requerimiento judicial, requerimiento tutela, auto de requerimiento, auto que requiere, auto requiere", 1, DIAS_HABILES, 60),
            new TipoTutela("Acción de tutela", TUTELA, "Auto que admite la tutela y pide el informe a la IPS.",
                    "tutela, acción de tutela, auto admisorio, admite tutela, admite la acción de tutela", 1, DIAS_HABILES, 90),
            new TipoTutela("Superintendencia Nacional de Salud", ENTE_CONTROL, "Requerimientos, traslados y quejas de la Supersalud.",
                    "supersalud, superintendencia nacional de salud, superintendencia de salud", 1, DIAS_HABILES, 110),
            new TipoTutela("Procuraduría", ENTE_CONTROL, null, "procuraduría, procuraduría general, procuraduría regional, procuraduría provincial", 3, DIAS_HABILES, 120),
            new TipoTutela("Defensoría del Pueblo", ENTE_CONTROL, null, "defensoría, defensoría del pueblo", 3, DIAS_HABILES, 130),
            new TipoTutela("Personería", ENTE_CONTROL, null, "personería, personería municipal, personería distrital", 3, DIAS_HABILES, 140),
            new TipoTutela("Contraloría", ENTE_CONTROL, null, "contraloría, contraloría general, contraloría departamental, contraloría municipal", 3, DIAS_HABILES, 150),
            new TipoTutela("Secretaría o Instituto de Salud", ENTE_CONTROL, "Autoridad de salud del departamento o del municipio.",
                    "secretaría de salud, secretaría departamental de salud, secretaría municipal de salud, instituto departamental de salud", 3, DIAS_HABILES, 160),
            new TipoTutela("Otro ente de control", ENTE_CONTROL, null, "ente de control, visita de inspección, requerimiento de información", 3, DIAS_HABILES, 190));

    private final TipoTutelaRepository repository;
    private final TutelaRepository tutelas;
    private final AuditoriaService auditoria;
    private final PermisoService permisos;

    public TipoTutelaService(TipoTutelaRepository repository, TutelaRepository tutelas, AuditoriaService auditoria, PermisoService permisos) {
        this.repository = repository;
        this.tutelas = tutelas;
        this.auditoria = auditoria;
        this.permisos = permisos;
    }

    /** Al arrancar. La primera vez siembra el catálogo y le da el módulo al Jefe SIAU, como en una instalación nueva; los demás roles se marcan en Permisos. */
    @Transactional
    public void inicializar() {
        if (repository.count() > 0) return;
        INICIALES.forEach(t -> repository.save(new TipoTutela(t.getNombre(), t.getClase(), t.getDescripcion(), t.getPalabras(), t.getPlazo(), t.getUnidad(), t.getOrden())));
        permisos.otorgarGrupo(PermisoService.JEFE_SIAU, "Tutelas");
    }

    @Transactional(readOnly = true)
    public List<TipoTutela> listar() {
        return repository.findAllByOrderByOrdenAscNombreAsc();
    }

    /** Crea ({@code id} null) o edita. {@code orden} null = se conserva o, si es nuevo, va antes que el general de su clase. */
    @Transactional
    public TipoTutela guardar(Long id, String nombre, String clase, String descripcion, String palabras, Long plazo, String unidad, Long orden,
                              String usuario, String ip) {
        String limpio = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (limpio.length() < 2 || limpio.length() > 100) throw new IllegalArgumentException("El nombre debe tener entre 2 y 100 caracteres.");
        if (!TUTELA.equals(clase) && !ENTE_CONTROL.equals(clase)) throw new IllegalArgumentException("Elija si es de tutela o de un ente de control.");
        if (!HORAS.equals(unidad) && !DIAS_HABILES.equals(unidad)) throw new IllegalArgumentException("Elija si el término va en horas o en días hábiles.");
        int maximo = HORAS.equals(unidad) ? MAX_PLAZO_HORAS : MAX_PLAZO_DIAS;
        if (plazo == null || plazo < 1 || plazo > maximo) {
            throw new IllegalArgumentException("El término debe estar entre 1 y " + maximo + (HORAS.equals(unidad) ? " horas." : " días hábiles."));
        }
        if (orden != null && (orden < 1 || orden > 999)) throw new IllegalArgumentException("El orden debe estar entre 1 y 999.");
        String detalle = descripcion == null || descripcion.isBlank() ? null : descripcion.trim();
        if (detalle != null && detalle.length() > 255) throw new IllegalArgumentException("La descripción es demasiado larga (máximo 255 caracteres).");
        String lista = Arrays.stream((palabras == null ? "" : palabras).split("[,;\\n]")).map(p -> p.trim().replaceAll("\\s+", " "))
                .filter(p -> !p.isEmpty()).distinct().collect(Collectors.joining(", "));
        if (lista.length() > 2000) throw new IllegalArgumentException("Son demasiadas palabras clave (máximo 2000 caracteres).");
        if (Arrays.stream(lista.split(", ")).anyMatch(p -> !p.isEmpty() && p.length() < 3)) {
            throw new IllegalArgumentException("Cada palabra clave debe tener al menos 3 letras.");
        }
        repository.findByNombreIgnoreCase(limpio).filter(t -> !t.getId().equals(id)).ifPresent(t -> {
            throw new IllegalArgumentException("Ya existe el tipo «" + t.getNombre() + "».");
        });

        TipoTutela t = id == null ? new TipoTutela() : buscar(id);
        CambiosAuditoria cambios = new CambiosAuditoria().dato("nombre", limpio)
                .cambio("Nombre", t.getNombre(), limpio).cambio("Clase", t.getClase(), clase).cambio("Descripción", t.getDescripcion(), detalle)
                .cambio("Palabras clave", t.getPalabras(), lista).cambio("Término", termino(t.getPlazo(), t.getUnidad()), termino(plazo.intValue(), unidad))
                .cambio("Orden", t.getOrden(), orden == null ? t.getOrden() : (Integer) orden.intValue());
        t.setNombre(limpio);
        t.setClase(clase);
        t.setDescripcion(detalle);
        t.setPalabras(lista);
        t.setPlazo(plazo.intValue());
        t.setUnidad(unidad);
        if (orden != null) t.setOrden(orden.intValue());
        else if (t.getOrden() == null) t.setOrden(TUTELA.equals(clase) ? 80 : 180);
        t = repository.saveAndFlush(t);
        auditar(t, id == null ? "CREACION_TIPO_TUTELA" : "EDICION_TIPO_TUTELA", usuario, ip, cambios);
        return t;
    }

    @Transactional
    public TipoTutela cambiarEstado(Long id, boolean activo, String usuario, String ip) {
        TipoTutela t = buscar(id);
        if (activo == t.getActivo()) return t;
        t.setActivo(activo);
        auditar(t, "EDICION_TIPO_TUTELA", usuario, ip, new CambiosAuditoria().dato("nombre", t.getNombre())
                .cambio("Estado", activo ? "Inactivo" : "Activo", activo ? "Activo" : "Inactivo"));
        return repository.save(t);
    }

    @Transactional
    public void eliminar(Long id, String usuario, String ip) {
        TipoTutela t = buscar(id);
        long enUso = tutelas.countByTipoId(id);
        if (enUso > 0) {
            throw new IllegalArgumentException("«" + t.getNombre() + "» está en " + enUso + " solicitud(es). Desactívelo en lugar de eliminarlo.");
        }
        if (repository.count() == 1) throw new IllegalArgumentException("Es el único tipo que queda: edítelo en lugar de eliminarlo.");
        repository.delete(t);
        auditar(t, "ELIMINACION_TIPO_TUTELA", usuario, ip, new CambiosAuditoria().dato("nombre", t.getNombre()));
    }

    /** "3 días hábiles", "48 horas". */
    public static String termino(Integer plazo, String unidad) {
        if (plazo == null) return null;
        if (HORAS.equals(unidad)) return plazo + (plazo == 1 ? " hora" : " horas");
        return plazo + (plazo == 1 ? " día hábil" : " días hábiles");
    }

    private TipoTutela buscar(Long id) {
        return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("Ese tipo ya no existe."));
    }

    private void auditar(TipoTutela t, String accion, String usuario, String ip, CambiosAuditoria detalle) {
        auditoria.registrar("SISTEMA", "TIPO-TUTELA-" + t.getId(), accion, usuario, ip, null, detalle.json());
    }
}
