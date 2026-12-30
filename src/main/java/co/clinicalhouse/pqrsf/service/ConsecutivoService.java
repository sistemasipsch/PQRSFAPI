package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.SerieConsecutivo;
import co.clinicalhouse.pqrsf.repository.EncuestaSatisfaccionRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.repository.SerieConsecutivoRepository;
import co.clinicalhouse.pqrsf.util.ConsecutivoAnual;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Entrega el siguiente número de cada formulario: PQRSF-CH-2026-00001, CH-REI-2026-00001, CH-SAT-2026-00001, TUT-CH-00001-26 y CH-2026-0001 (salidas). */
@Service
public class ConsecutivoService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ConsecutivoService.class);

    public static final String PQRSF = "PQRSF-CH";
    public static final String REINTEGRO = "CH-REI";
    public static final String TUTELA = "TUT-CH";
    public static final String SATISFACCION = "CH-SAT";
    /** Respuestas a PQRSF y reintegros, y solicitudes internas: comparten la cuenta. */
    public static final String SALIDA = "CH";

    /** Lo que ocupan en un consecutivo el año, los guiones y el número. */
    private static final int LARGO_FIJO = 16;
    private static final int LARGO_COLUMNA = 255;
    /** Columnas donde se guarda un consecutivo o su prefijo. */
    private static final Map<String, String> COLUMNAS = Map.of(
            "pqrsf", "consecutivo",
            "reintegros", "consecutivo",
            "encuestas_satisfaccion", "consecutivo",
            "salidas", "consecutivo",
            "solicitudes_correo", "consecutivo",
            "correos_revisados", "consecutivo",
            "auditoria_pqrsf", "entidad_id",
            "series_consecutivo", "prefijo");
    /** Antes de este año no hay solicitudes en el sistema. */
    private static final int PRIMER_ANIO = 2020;

    /** Una numeración como se ve en Configuración. {@code ultimo} es null si este año no ha salido ninguno con ese prefijo. */
    public record Serie(String base, String modulo, String prefijo, int anio, String ultimo, String siguiente, int numero,
                        boolean original, boolean activo, boolean principal, String moduloBase, boolean anioAlFinal) {}

    private record Modulo(String base, String nombre, Function<String, Optional<String>> mayor, Predicate<String> existe, int cifras, boolean anioAlFinal) {
        private Modulo(String base, String nombre, Function<String, Optional<String>> mayor, Predicate<String> existe, int cifras) {
            this(base, nombre, mayor, existe, cifras, false);
        }
    }

    private final SerieConsecutivoRepository series;
    private final AuditoriaService auditoria;
    private final JdbcTemplate bd;
    private final List<Modulo> modulos;
    @org.springframework.beans.factory.annotation.Value("${app.modulos.tutelas:false}")
    private boolean conTutelas;

    public ConsecutivoService(SerieConsecutivoRepository series, AuditoriaService auditoria, JdbcTemplate bd, PqrsfRepository pqrsf,
                              ReintegroRepository reintegros, EncuestaSatisfaccionRepository encuestas,
                              co.clinicalhouse.pqrsf.repository.SalidaRepository salidas, co.clinicalhouse.pqrsf.repository.TutelaRepository tutelas) {
        this.series = series;
        this.auditoria = auditoria;
        this.bd = bd;
        this.modulos = List.of(
                new Modulo(PQRSF, "PQRSF", pqrsf::findMayorConsecutivo, c -> pqrsf.findByConsecutivo(c).isPresent(), 5),
                new Modulo(REINTEGRO, "Reintegros", reintegros::findMayorConsecutivo, c -> reintegros.findByConsecutivo(c).isPresent(), 5),
                new Modulo(TUTELA, "Tutelas", tutelas::findMayorConsecutivo, tutelas::existsByConsecutivo, 5, true),
                new Modulo(SATISFACCION, "Satisfacción", encuestas::findMayorConsecutivo, encuestas::existsByConsecutivo, 5),
                new Modulo(SALIDA, "Respuestas y solicitudes internas", salidas::findMayorConsecutivo, salidas::existsByConsecutivo, 4));
    }

    /** Al arrancar: agranda las columnas de las bases creadas cuando el prefijo era corto (Hibernate no cambia el tamaño de las que ya existen). */
    public void ampliarColumnas() {
        COLUMNAS.forEach((tabla, columna) -> {
            try {
                if (largo(tabla, columna) < LARGO_COLUMNA) {
                    bd.execute("ALTER TABLE " + tabla + " ALTER COLUMN " + columna + " SET DATA TYPE VARCHAR(" + LARGO_COLUMNA + ")");
                }
            } catch (org.springframework.dao.DataAccessException e) {
                log.error("No se pudo ampliar {}.{}: los prefijos largos no se aceptarán hasta aplicar migration_v20", tabla, columna, e);
            }
        });
    }

    private int largo(String tabla, String columna) {
        Integer largo = bd.queryForObject("SELECT MAX(character_maximum_length) FROM information_schema.columns "
                + "WHERE table_schema = current_schema() AND table_name = ? AND column_name = ?", Integer.class, tabla, columna);
        return largo == null ? LARGO_COLUMNA : largo;
    }

    /** Al arrancar: crea las series que falten. */
    @Transactional
    public void inicializar() {
        modulos.stream().map(Modulo::base).filter(b -> !series.existsById(b)).forEach(b -> series.save(new SerieConsecutivo(b)));
        // Antes solo una podía estar activa: la agregada que lo estuviera era la que se usaba, y lo sigue siendo
        for (Modulo m : modulos) {
            List<SerieConsecutivo> agregadas = agregadas(m.base());
            boolean elegida = series.findById(m.base()).filter(SerieConsecutivo::isPrincipal).isPresent()
                    || agregadas.stream().anyMatch(SerieConsecutivo::isPrincipal);
            if (!elegida) agregadas.stream().filter(SerieConsecutivo::isActivo).findFirst().ifPresent(s -> s.setPrincipal(true));
        }
    }

    /** Siguiente número del año en curso (hora de Colombia). El turno se conserva hasta que termina la transacción de quien radica. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String siguiente(String base, Function<String, Optional<String>> mayorDelAnio, Predicate<String> yaExiste) {
        return siguiente(base, anioActual(), mayorDelAnio, yaExiste);
    }

    /** Igual, con la numeración que eligió el funcionario en la radicación manual. Sin elegir, la principal. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String siguienteCon(String elegida, String base, Function<String, Optional<String>> mayorDelAnio, Predicate<String> yaExiste) {
        if (elegida == null || elegida.isBlank()) return siguiente(base, mayorDelAnio, yaExiste);
        reservar(base);
        SerieConsecutivo s = buscar(elegida.trim());
        if (!s.getModulo().equals(base) || !s.isActivo()) {
            throw new IllegalArgumentException("El consecutivo elegido ya no está activo. Elija otro.");
        }
        int anio = anioActual();
        return ConsecutivoAnual.siguiente(s.getPrefijo(), anio, s.minimo(anio), modulo(base).cifras(), modulo(base).anioAlFinal(), mayorDelAnio, yaExiste);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public String siguiente(String base, int anio, Function<String, Optional<String>> mayorDelAnio, Predicate<String> yaExiste) {
        reservar(base); // el turno es del módulo, sea cual sea la numeración que use
        SerieConsecutivo s = enUso(modulo(base));
        return ConsecutivoAnual.siguiente(s.getPrefijo(), anio, s.minimo(anio), modulo(base).cifras(), modulo(base).anioAlFinal(), mayorDelAnio, yaExiste);
    }

    // =====================================================================
    // CONFIGURACIÓN → CONSECUTIVOS
    // =====================================================================

    /** Cómo va cada numeración este año, por módulo y con la original primero. No gasta números. */
    @Transactional(readOnly = true)
    public List<Serie> listar() {
        return modulos.stream().filter(m -> conTutelas || !m.base().equals(TUTELA)).flatMap(m -> {
            SerieConsecutivo original = series.findById(m.base()).orElseGet(() -> new SerieConsecutivo(m.base()));
            return Stream.concat(Stream.of(original), agregadas(m.base()).stream()).map(s -> ver(m, s));
        }).toList();
    }

    /** Agrega una numeración a un módulo. Queda inactiva, salvo que se pida activarla de una vez. */
    @Transactional
    public Serie crear(String modulo, String prefijo, boolean activar, String usuario, String ip) {
        Modulo m = modulo(modulo);
        reservarTodas();
        int n = agregadas(m.base()).stream().mapToInt(s -> Integer.parseInt(s.getBase().substring(m.base().length() + 1))).max().orElse(1) + 1;
        SerieConsecutivo s = new SerieConsecutivo(m.base() + "_" + n, m.base());
        configurar(m, s, prefijo, 1);
        s.setActivo(activar);
        series.save(s);
        Serie nueva = ver(m, s);
        auditar(s, usuario, ip, new CambiosAuditoria().dato("accion", "Consecutivo creado").dato("modulo", m.nombre())
                .dato("prefijo", nueva.prefijo()).dato("siguiente", nueva.siguiente()).dato("activo", activar));
        return nueva;
    }

    /** Cambia el prefijo; la cuenta sigue en el número en que iba. Solo afecta a los que salgan después: los ya entregados no se tocan. */
    @Transactional
    public Serie guardar(String base, String prefijo, String usuario, String ip) {
        reservarTodas();
        SerieConsecutivo s = buscar(base);
        Modulo m = modulo(s.getModulo());
        Serie antes = ver(m, s);
        configurar(m, s, prefijo, antes.numero());
        series.save(s);

        Serie despues = ver(m, s);
        CambiosAuditoria detalle = new CambiosAuditoria();
        detalle.cambio("Prefijo", antes.prefijo(), despues.prefijo());
        detalle.cambio("Próximo consecutivo", antes.siguiente(), despues.siguiente());
        if (detalle.hayCambios()) auditar(s, usuario, ip, detalle);
        return despues;
    }

    /** Activa o desactiva una numeración, sin tocar las demás. La principal no se desactiva: el módulo se quedaría sin número para la web y el correo. */
    @Transactional
    public Serie cambiarEstado(String base, boolean activo, String usuario, String ip) {
        reservarTodas();
        SerieConsecutivo s = buscar(base);
        Modulo m = modulo(s.getModulo());
        if (activo == s.isActivo()) return ver(m, s);
        if (!activo && enUso(m).getBase().equals(base)) {
            throw new IllegalArgumentException("Es el principal de " + m.nombre() + ". Marque otro como principal antes de desactivarlo.");
        }
        s.setActivo(activo);
        series.save(s);
        auditar(s, usuario, ip, new CambiosAuditoria().dato("modulo", m.nombre()).dato("prefijo", s.getPrefijo())
                .cambio("Estado", activo ? "Inactivo" : "Activo", activo ? "Activo" : "Inactivo"));
        return ver(m, s);
    }

    /** La que usan los formularios web y el correo. Queda activa; las demás no cambian de estado. */
    @Transactional
    public Serie hacerPrincipal(String base, String usuario, String ip) {
        reservarTodas();
        SerieConsecutivo s = buscar(base);
        Modulo m = modulo(s.getModulo());
        SerieConsecutivo antes = enUso(m);
        if (antes.getBase().equals(base)) return ver(m, s);
        antes.setPrincipal(false);
        s.setPrincipal(true);
        s.setActivo(true);
        series.saveAll(List.of(antes, s));
        auditar(s, usuario, ip, new CambiosAuditoria().cambio("Consecutivo principal de " + m.nombre(), antes.getPrefijo(), s.getPrefijo()));
        return ver(m, s);
    }

    /** Solo las agregadas que no sean la principal ni hayan entregado números: las demás se desactivan. */
    @Transactional
    public void eliminar(String base, String usuario, String ip) {
        reservarTodas();
        SerieConsecutivo s = buscar(base);
        Modulo m = modulo(s.getModulo());
        if (s.esOriginal()) throw new IllegalArgumentException("El consecutivo original de " + m.nombre() + " no se puede eliminar.");
        if (enUso(m).getBase().equals(base)) throw new IllegalArgumentException("Es el principal. Marque otro como principal antes de eliminarlo.");
        if (yaEntrego(m, s.getPrefijo())) {
            throw new IllegalArgumentException("Ya hay solicitudes con el prefijo " + s.getPrefijo() + ": no se puede eliminar, déjelo inactivo.");
        }
        series.delete(s);
        auditar(s, usuario, ip, new CambiosAuditoria().dato("accion", "Consecutivo eliminado").dato("modulo", m.nombre()).dato("prefijo", s.getPrefijo()));
    }

    /** Valida y aplica el prefijo. {@code desde}: número en que sigue la cuenta, o el siguiente libre si ya se usó con ese prefijo. */
    private void configurar(Modulo m, SerieConsecutivo s, String prefijo, int desde) {
        String nuevo = prefijo == null ? "" : prefijo.trim().toUpperCase();
        if (!nuevo.matches("[A-Z]+(-[A-Z]+)*")) {
            throw new IllegalArgumentException("El prefijo debe tener solo letras y guiones, sin tildes ni espacios. Ejemplo: PQRSF-CH.");
        }
        // No es una regla del prefijo: es lo que cabe en la base de datos. Pasarse impediría radicar
        int cabe = COLUMNAS.entrySet().stream().mapToInt(c -> largo(c.getKey(), c.getValue())).min().orElse(LARGO_COLUMNA) - LARGO_FIJO;
        if (nuevo.length() > cabe) throw new IllegalArgumentException("Ese prefijo no cabe en la base de datos (hasta " + cabe + " letras).");
        for (SerieConsecutivo otra : series.findAll()) {
            if (!otra.getBase().equals(s.getBase()) && (nuevo.equals(otra.getPrefijo()) || nuevo.equals(otra.getBase()))) {
                throw new IllegalArgumentException(otra.getModulo().equals(m.base()) ? "Ya hay un consecutivo de " + m.nombre() + " con el prefijo " + nuevo + "."
                        : "El prefijo " + nuevo + " es de otro módulo.");
            }
        }
        if (modulos.stream().anyMatch(x -> x != m && yaEntrego(x, nuevo))) {
            throw new IllegalArgumentException("El prefijo " + nuevo + " es de otro módulo: ya hay solicitudes con él.");
        }
        s.configurar(nuevo, desde, anioActual());
    }

    private static boolean yaEntrego(Modulo m, String prefijo) {
        return IntStream.rangeClosed(PRIMER_ANIO, anioActual()).anyMatch(a -> m.mayor().apply(ConsecutivoAnual.clave(prefijo, a, m.anioAlFinal())).isPresent());
    }

    private List<SerieConsecutivo> agregadas(String modulo) {
        return series.findByModulo(modulo).stream()
                .sorted(Comparator.comparingInt((SerieConsecutivo s) -> s.getBase().length()).thenComparing(SerieConsecutivo::getBase)).toList();
    }

    /** La principal: la numeración con la que salen los números de un módulo si nadie elige otra. */
    private SerieConsecutivo enUso(Modulo m) {
        return agregadas(m.base()).stream().filter(SerieConsecutivo::isPrincipal).findFirst().orElseGet(() -> reservar(m.base()));
    }

    private Modulo modulo(String base) {
        return modulos.stream().filter(x -> x.base().equals(base)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Elija el módulo del consecutivo."));
    }

    private SerieConsecutivo buscar(String base) {
        return series.findById(base).orElseThrow(() -> new IllegalArgumentException("Ese consecutivo ya no existe."));
    }

    /** En orden y todas: así dos cambios a la vez no pueden dejar el mismo prefijo en dos numeraciones, ni cambiar la que se está usando. */
    private void reservarTodas() {
        modulos.stream().map(Modulo::base).sorted().forEach(this::reservar);
    }

    private void auditar(SerieConsecutivo s, String usuario, String ip, CambiosAuditoria detalle) {
        auditoria.registrar("SISTEMA", s.getBase(), "CONFIGURACION_CONSECUTIVOS", usuario, ip, null, detalle.json());
    }

    private Serie ver(Modulo m, SerieConsecutivo s) {
        int anio = anioActual();
        String siguiente = ConsecutivoAnual.siguiente(s.getPrefijo(), anio, s.minimo(anio), m.cifras(), m.anioAlFinal(), m.mayor(), m.existe());
        return new Serie(s.getBase(), m.nombre(), s.getPrefijo(), anio,
                m.mayor().apply(ConsecutivoAnual.clave(s.getPrefijo(), anio, m.anioAlFinal())).orElse(null), siguiente,
                ConsecutivoAnual.numeroDe(siguiente, m.anioAlFinal()), s.esOriginal(), s.isActivo(),
                agregadas(m.base()).stream().filter(SerieConsecutivo::isPrincipal).findFirst().map(p -> p.getBase().equals(s.getBase())).orElse(s.esOriginal()),
                m.base(), m.anioAlFinal());
    }

    private SerieConsecutivo reservar(String base) {
        return series.reservar(base).orElseThrow(() -> new IllegalStateException("Falta la serie de consecutivos " + base + ". Reinicie el servidor."));
    }

    private static int anioActual() {
        return ConsecutivoAnual.anioActual(Clock.systemUTC());
    }
}
