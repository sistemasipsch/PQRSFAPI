package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.util.LibroExcel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Encuesta de satisfacción de servicios: se llena en Google Forms y sus respuestas entran solas desde la hoja de Google
 * ({@link HojaRespuestasService}) o con el Excel que descarga la hoja. Solo entran las nuevas.
 */
@Service
public class EncuestaServicioService {

    public static final String GRUPO = "Satisfacción de servicios";
    private static final int LOTE = 1000;
    private static final LocalDateTime DIA_CERO = LocalDateTime.of(1899, 12, 30, 0, 0);
    private static final DateTimeFormatter FECHA_TEXTO = DateTimeFormatter.ofPattern("d/M/yyyy H:mm:ss");

    /** La encuesta nombra esta sede distinto que el catálogo. */
    private static final Map<String, String> SEDE_EN_ENCUESTA = Map.of("av 0 ips clinical house", "sede avenida cero");

    /** Columna de la tabla → con qué se reconoce su pregunta, sin tildes ni signos. Así no importa si cambian de lugar. */
    private static final Map<String, String> PREGUNTAS = new LinkedHashMap<>();
    static {
        PREGUNTAS.put("fecha", "MARCA TEMPORAL");
        PREGUNTAS.put("responsable", "RESPONSABLE DE APLICAR");
        PREGUNTAS.put("paciente", "PERSONA QUE RECIBE EL SERVICIO");
        PREGUNTAS.put("documento", "DOCUMENTO DE IDENTIDAD");
        PREGUNTAS.put("telefono", "TELEFONO");
        PREGUNTAS.put("aseguradora", "ASEGURADORA");
        PREGUNTAS.put("sede", "EN QUE SEDE");
        PREGUNTAS.put("servicio", "QUE SERVICIO RECIBIO");
        PREGUNTAS.put("profesional", "PROFESIONAL QUE LO ATENDIO");
        PREGUNTAS.put("atencion", "ATENCION RECIBIDA POR PARTE DEL PERSONAL");
        PREGUNTAS.put("oportunidad", "OPORTUNIDAD EN LA ATENCION");
        PREGUNTAS.put("canales", "CANALES QUE TIENE");
        PREGUNTAS.put("experiencia", "EXPERIENCIA GLOBAL");
        PREGUNTAS.put("recomendaria", "RECOMENDARIA LOS SERVICIOS");
        PREGUNTAS.put("mejorar", "GUSTARIA QUE MEJOREMOS");
        PREGUNTAS.put("gusta", "ESPERA ENCONTRAR");
    }

    /** Datos por los que se filtra y se agrupa → su columna. */
    public static final Map<String, String> DIMENSIONES = new LinkedHashMap<>();
    static {
        DIMENSIONES.put("sede", "sede");
        DIMENSIONES.put("aseguradora", "aseguradora");
        DIMENSIONES.put("servicio", "servicio");
        DIMENSIONES.put("profesional", "profesional_grupo");
        DIMENSIONES.put("responsable", "responsable_grupo");
        DIMENSIONES.put("atencion", "atencion");
        DIMENSIONES.put("oportunidad", "oportunidad");
        DIMENSIONES.put("canales", "canales");
        DIMENSIONES.put("experiencia", "experiencia");
        DIMENSIONES.put("recomendaria", "recomendaria");
    }
    public static final String SIN_DATO = "Sin dato";

    private static final List<String> COLUMNAS = List.of("clave", "fecha", "paciente", "documento", "telefono", "aseguradora", "sede", "servicio",
            "profesional", "profesional_grupo", "responsable", "responsable_grupo", "atencion", "oportunidad", "canales", "experiencia",
            "recomendaria", "mejorar", "gusta", "cargado_el");

    private final JdbcTemplate bd;
    private final AuditoriaService auditoria;

    public EncuestaServicioService(JdbcTemplate bd, AuditoriaService auditoria) {
        this.bd = bd;
        this.auditoria = auditoria;
    }

    // ---------- Carga ----------

    /** {@code omitidas}: filas sin fecha o sin ninguna respuesta. */
    public record Carga(int leidas, int nuevas, int repetidas, int omitidas) {}

    @Transactional
    public synchronized Carga cargar(MultipartFile archivo, String usuario, String ip, String agente) {
        if (archivo == null || archivo.isEmpty()) throw new IllegalArgumentException("Seleccione el Excel con las respuestas.");
        Path temporal = null;
        try {
            temporal = Files.createTempFile("encuesta-servicios", ".xlsx");
            archivo.transferTo(temporal);
            Carga c = cargar(temporal);
            auditoria.registrar("ENCUESTA_SERVICIOS", "CARGA", "CARGA_ENCUESTAS_SERVICIOS", usuario, ip, agente,
                    new CambiosAuditoria().dato("nuevas", c.nuevas()).dato("repetidas", c.repetidas()).dato("omitidas", c.omitidas()).json());
            return c;
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer el archivo. Intente de nuevo.");
        } finally {
            if (temporal != null) temporal.toFile().delete(); // trae datos de pacientes
        }
    }

    /**
     * Guarda las filas nuevas de la hoja de Google. Los números llegan como en el Excel, para que la misma respuesta tenga la misma huella.
     *
     * @throws IllegalArgumentException si casi todas parecen nuevas aunque son anteriores a lo ya guardado: se duplicarían
     */
    @Transactional
    public synchronized Carga agregar(List<String> titulos, List<List<String>> filas) {
        Map<String, Integer> donde = new HashMap<>();
        ubicar(titulos, donde);
        if (!donde.containsKey("fecha")) throw new IllegalArgumentException("La hoja no tiene la columna «Marca temporal» en la primera fila.");
        Timestamp ultima = bd.queryForObject("SELECT MAX(fecha) FROM encuestas_servicios", Timestamp.class);
        Entrada e = new Entrada();
        for (List<String> fila : filas) {
            Object[] datos = e.fila(fila, donde);
            if (datos != null && ultima != null && !((Timestamp) datos[1]).after(ultima)) e.atrasadas++;
        }
        if (e.atrasadas > 100 && e.atrasadas > filas.size() / 5)
            throw new IllegalArgumentException("La hoja trae " + e.atrasadas + " respuestas antiguas que no están guardadas. Para no duplicarlas no se cargó nada: "
                    + "suba una vez el Excel completo y después siguen entrando solas.");
        guardar(e.lote);
        return e.carga();
    }

    /** Va separando las filas nuevas de las que ya estaban. */
    private final class Entrada {
        private final Set<String> guardadas = new HashSet<>(bd.queryForList("SELECT clave FROM encuestas_servicios", String.class));
        private final Timestamp ahora = Timestamp.valueOf(LocalDateTime.now());
        private final List<Object[]> lote = new ArrayList<>(LOTE);
        private int leidas, nuevas, repetidas, omitidas, atrasadas;

        /** Los datos si es nueva; si no, null. */
        Object[] fila(List<String> fila, Map<String, Integer> donde) {
            if (fila.stream().allMatch(String::isBlank)) return null;
            leidas++;
            Object[] datos = datos(fila, donde, ahora);
            if (datos == null) omitidas++;
            else if (!guardadas.add((String) datos[0])) repetidas++;
            else {
                nuevas++;
                lote.add(datos);
                return datos;
            }
            return null;
        }

        Carga carga() { return new Carga(leidas, nuevas, repetidas, omitidas); }
    }

    private Carga cargar(Path archivo) {
        Map<String, Integer> donde = new HashMap<>();
        Entrada e = new Entrada();

        LibroExcel.leer(archivo, (puesto, fila) -> {
            if (puesto == 0) { // las preguntas están en la primera fila; solo se lee la primera hoja que las tenga
                if (donde.containsKey("fecha")) return false;
                ubicar(fila, donde);
                return donde.containsKey("fecha");
            }
            e.fila(fila, donde);
            if (e.lote.size() == LOTE) guardar(e.lote);
            return true;
        });
        if (!donde.containsKey("fecha"))
            throw new IllegalArgumentException("Este Excel no es el de la encuesta: no tiene la columna «Marca temporal» en la primera fila.");
        guardar(e.lote);
        return e.carga();
    }

    private static void ubicar(List<String> encabezado, Map<String, Integer> donde) {
        for (int i = 0; i < encabezado.size(); i++) {
            String titulo = limpio(encabezado.get(i));
            for (Map.Entry<String, String> p : PREGUNTAS.entrySet())
                if (titulo.contains(p.getValue())) donde.putIfAbsent(p.getKey(), i);
        }
        if (!donde.containsKey("fecha")) {
            donde.clear();
            return;
        }
        List<String> faltan = PREGUNTAS.keySet().stream().filter(p -> !donde.containsKey(p)).toList();
        if (!faltan.isEmpty())
            throw new IllegalArgumentException("A las respuestas les faltan preguntas de la encuesta o cambiaron de nombre: " + String.join(", ", faltan) + ".");
    }

    private void guardar(List<Object[]> lote) {
        if (lote.isEmpty()) return;
        bd.batchUpdate("INSERT INTO encuestas_servicios (" + String.join(", ", COLUMNAS) + ") VALUES (?" + ", ?".repeat(COLUMNAS.size() - 1) + ")", lote);
        lote.clear();
    }

    /** Valores en el orden de COLUMNAS; null si la fila no sirve. */
    private static Object[] datos(List<String> fila, Map<String, Integer> donde, Timestamp ahora) {
        Map<String, String> v = new HashMap<>();
        donde.forEach((campo, i) -> v.put(campo, i < fila.size() ? fila.get(i).replace("\u0000", "").trim() : ""));
        LocalDateTime fecha = fecha(v.get("fecha"));
        boolean respondida = List.of("atencion", "oportunidad", "canales", "experiencia", "recomendaria").stream().anyMatch(c -> !v.get(c).isEmpty());
        if (fecha == null || !respondida) return null;
        return new Object[]{huella(fecha + "|" + limpio(v.get("documento"))), Timestamp.valueOf(fecha),
                corto(v.get("paciente"), 200), corto(v.get("documento"), 60), corto(v.get("telefono"), 60),
                corto(v.get("aseguradora"), 150), corto(v.get("sede"), 150), corto(v.get("servicio"), 200),
                corto(v.get("profesional"), 500), grupo(v.get("profesional")), corto(v.get("responsable"), 500), grupo(v.get("responsable")),
                respuesta(v.get("atencion")), respuesta(v.get("oportunidad")), respuesta(v.get("canales")), respuesta(v.get("experiencia")),
                respuesta(v.get("recomendaria")), corto(v.get("mejorar"), 10000), corto(v.get("gusta"), 10000), ahora};
    }

    /** Número de serie de Excel («46055,38») o texto («2/02/2026 9:19:59»). */
    private static LocalDateTime fecha(String v) {
        try {
            if (v.matches("\\d+(\\.\\d+)?"))
                return DIA_CERO.plusSeconds(new BigDecimal(v).multiply(BigDecimal.valueOf(86400)).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact());
            return LocalDateTime.parse(v.replaceAll("\\s+", " "), FECHA_TEXTO);
        } catch (DateTimeParseException | ArithmeticException e) {
            return null;
        }
    }

    private static String corto(String v, int max) {
        String s = v.replaceAll("[ \\t]+", " ").trim();
        return s.isEmpty() ? null : s.length() > max ? s.substring(0, max) : s;
    }

    private static String respuesta(String v) {
        String s = corto(v, 40);
        return s == null ? null : s.toLowerCase(Locale.ROOT).replace("sí", "si");
    }

    /** «Dra.  Ana Pérez - Fisioterapeuta.» → «DRA ANA PEREZ FISIOTERAPEUTA»; null si no dice nada. */
    private static String grupo(String v) {
        String s = limpio(v);
        return s.length() < 3 || s.matches("NINGUN[AO]|N A|NO APLICA|NO SABE|NO RECUERDA|\\d+") ? null : s.length() > 120 ? s.substring(0, 120).trim() : s;
    }

    private static String limpio(String v) {
        return Normalizer.normalize(v == null ? "" : v, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", " ").trim();
    }

    private static String huella(String v) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- Consulta ----------

    /** {@code valores}: filtros por dimensión; {@code alcance}: sedes que ve el usuario, en minúsculas (null = todas). */
    public record Filtro(LocalDate desde, LocalDate hasta, Map<String, String> valores, String termino, boolean conComentario, Set<String> alcance) {
        public static Filtro de(LocalDate desde, LocalDate hasta, Set<String> alcance) {
            return new Filtro(desde, hasta, Map.of(), null, false, alcance);
        }
    }

    private static String donde(Filtro f, List<Object> datos) {
        StringBuilder s = new StringBuilder(" WHERE 1 = 1");
        if (f.desde() != null) {
            s.append(" AND fecha >= ?");
            datos.add(Timestamp.valueOf(f.desde().atStartOfDay()));
        }
        if (f.hasta() != null) {
            s.append(" AND fecha < ?");
            datos.add(Timestamp.valueOf(f.hasta().plusDays(1).atStartOfDay()));
        }
        f.valores().forEach((d, v) -> {
            String columna = DIMENSIONES.get(d);
            if (columna == null || v == null || v.isBlank()) return;
            if (v.equals(SIN_DATO)) s.append(" AND ").append(columna).append(" IS NULL");
            else {
                s.append(" AND ").append(columna).append(" = ?");
                datos.add(v);
            }
        });
        if (f.alcance() != null) {
            Set<String> suyas = new LinkedHashSet<>(f.alcance());
            f.alcance().forEach(x -> Optional.ofNullable(SEDE_EN_ENCUESTA.get(x)).ifPresent(suyas::add));
            s.append(" AND (sede IS NULL");
            if (!suyas.isEmpty()) s.append(" OR LOWER(sede) IN (?").append(", ?".repeat(suyas.size() - 1)).append(")");
            s.append(")");
            datos.addAll(suyas);
        }
        if (f.conComentario()) s.append(" AND (LENGTH(mejorar) > 3 OR LENGTH(gusta) > 3)");
        if (f.termino() != null && !f.termino().isBlank()) {
            List<String> en = List.of("paciente", "documento", "profesional", "mejorar", "gusta");
            s.append(" AND (").append(String.join(" OR ", en.stream().map(c -> "LOWER(" + c + ") LIKE ? ESCAPE '!'").toList())).append(")");
            String t = "%" + f.termino().trim().toLowerCase(Locale.ROOT).replaceAll("([!%_])", "!$1") + "%";
            en.forEach(c -> datos.add(t));
        }
        return s.toString();
    }

    /** Una columna de datos: los textos distintos y, por cada respuesta, la posición del suyo (-1 = sin dato). */
    public record Columna(List<String> valores, int[] filas) {}

    /** Lo que necesitan las gráficas, sin datos personales. Va por columnas porque son decenas de miles de respuestas. */
    @Transactional(readOnly = true)
    public Map<String, Object> datos(Filtro f) {
        List<Object> con = new ArrayList<>();
        String sql = "SELECT fecha, " + String.join(", ", DIMENSIONES.values()) + " FROM encuestas_servicios" + donde(f, con) + " ORDER BY fecha";
        List<String> campos = new ArrayList<>(List.of("fecha"));
        campos.addAll(DIMENSIONES.keySet());
        List<Map<String, Integer>> textos = new ArrayList<>();
        List<List<Integer>> filas = new ArrayList<>();
        campos.forEach(c -> {
            textos.add(new LinkedHashMap<>());
            filas.add(new ArrayList<>());
        });
        bd.query(sql, r -> {
            for (int i = 0; i < campos.size(); i++) {
                String v = i == 0 ? r.getTimestamp(1).toLocalDateTime().toLocalDate().toString() : r.getString(i + 1);
                Map<String, Integer> t = textos.get(i);
                Integer puesto = -1;
                if (v != null) {
                    puesto = t.get(v);
                    if (puesto == null) t.put(v, puesto = t.size());
                }
                filas.get(i).add(puesto);
            }
        }, con.toArray());
        Map<String, Object> columnas = new LinkedHashMap<>();
        for (int i = 0; i < campos.size(); i++)
            columnas.put(campos.get(i), new Columna(List.copyOf(textos.get(i).keySet()), filas.get(i).stream().mapToInt(Integer::intValue).toArray()));
        return Map.of("total", filas.get(0).size(), "columnas", columnas);
    }

    /** Cuántas hay y de cuándo es la última. */
    @Transactional(readOnly = true)
    public Map<String, Object> estado(Set<String> alcance) {
        List<Object> con = new ArrayList<>();
        String donde = donde(Filtro.de(null, null, alcance), con);
        return bd.queryForObject("SELECT COUNT(*), MAX(fecha), MAX(cargado_el) FROM encuestas_servicios" + donde, (r, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("total", r.getLong(1));
            m.put("ultimaRespuesta", r.getTimestamp(2) == null ? null : r.getTimestamp(2).toLocalDateTime());
            m.put("ultimaCarga", r.getTimestamp(3) == null ? null : r.getTimestamp(3).toLocalDateTime());
            return m;
        }, con.toArray());
    }

    public record Respuesta(Long id, LocalDateTime fecha, String paciente, String documento, String telefono, String aseguradora, String sede,
                            String servicio, String profesional, String responsable, String atencion, String oportunidad, String canales,
                            String experiencia, String recomendaria, String mejorar, String gusta) {}

    /** Las respuestas completas, de la más reciente a la más antigua. */
    @Transactional(readOnly = true)
    public Map<String, Object> respuestas(Filtro f, int pagina, int tamano) {
        List<Object> con = new ArrayList<>();
        String donde = donde(f, con);
        long total = Objects.requireNonNull(bd.queryForObject("SELECT COUNT(*) FROM encuestas_servicios" + donde, Long.class, con.toArray()));
        int cuantas = Math.max(1, Math.min(tamano, 100));
        con.add(cuantas);
        con.add((long) Math.max(0, pagina) * cuantas);
        List<Respuesta> lista = bd.query("SELECT * FROM encuestas_servicios" + donde + " ORDER BY fecha DESC, id DESC LIMIT ? OFFSET ?",
                (r, i) -> new Respuesta(r.getLong("id"), r.getTimestamp("fecha").toLocalDateTime(), r.getString("paciente"), r.getString("documento"),
                        r.getString("telefono"), r.getString("aseguradora"), r.getString("sede"), r.getString("servicio"), r.getString("profesional"),
                        r.getString("responsable"), r.getString("atencion"), r.getString("oportunidad"), r.getString("canales"),
                        r.getString("experiencia"), r.getString("recomendaria"), r.getString("mejorar"), r.getString("gusta")), con.toArray());
        return Map.of("content", lista, "totalElements", total, "totalPages", (total + cuantas - 1) / cuantas);
    }

    // ---------- Excel dinámico ----------

    /** Tablero de Excel con tablas y gráficas dinámicas. No lleva el nombre, el documento ni el teléfono de los pacientes. */
    @Transactional(readOnly = true)
    public void excel(Filtro f, String descripcion, java.io.OutputStream salida) throws IOException {
        List<Object> con = new ArrayList<>();
        String donde = donde(f, con);
        long total = Objects.requireNonNull(bd.queryForObject("SELECT COUNT(*) FROM encuestas_servicios" + donde, Long.class, con.toArray()));
        if (total == 0) throw new IllegalArgumentException("No hay respuestas con esos filtros.");
        TableroExcel.escribir(salida, total, descripcion, hoja ->
                bd.query("SELECT * FROM encuestas_servicios" + donde + " ORDER BY fecha DESC, id DESC",
                        (org.springframework.jdbc.core.RowCallbackHandler) r -> hoja.fila(r.getTimestamp("fecha").toLocalDateTime(),
                                new String[]{r.getString("sede"), r.getString("aseguradora"), r.getString("servicio"), r.getString("profesional_grupo"),
                                        r.getString("responsable_grupo")},
                                new String[]{r.getString("atencion"), r.getString("oportunidad"), r.getString("canales"), r.getString("experiencia"),
                                        r.getString("recomendaria")},
                                r.getString("mejorar"), r.getString("gusta")), con.toArray()));
    }
}
