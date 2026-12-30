package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.service.EncuestaServicioService.Carga;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Trae las respuestas nuevas de la hoja de Google de la encuesta de servicios. SOLO LEE: nunca escribe, ordena ni borra en la hoja.
 * <ul>
 *   <li>El permiso que se le pide a Google es el de solo lectura ({@link #SOLO_LECTURA}): con él, Google rechaza cualquier cambio,
 *       aunque por error compartan la hoja con la cuenta como «Editor».</li>
 *   <li>A la hoja solo se le hacen consultas GET (ver {@link #consultar}). No agregue aquí otro método ni otro permiso.</li>
 * </ul>
 */
@Service
public class HojaRespuestasService {

    private static final Logger log = LoggerFactory.getLogger(HojaRespuestasService.class);
    static final String SOLO_LECTURA = "https://www.googleapis.com/auth/spreadsheets.readonly";
    private static final int BLOQUE = 5000;
    /** Filas que se vuelven a leer por si dos respuestas entraron a la vez. */
    private static final int REPASO = 50;
    private static final Pattern ENLACE = Pattern.compile("/spreadsheets/d/([\\w-]{20,})");

    private final EncuestaServicioService encuestas;
    private final AuditoriaService auditoria;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Value("${app.hoja-respuestas.enlace:}")
    private String enlace;
    @Value("${app.hoja-respuestas.credencial:}")
    private String credencial;
    @Value("${app.hoja-respuestas.url-hojas:https://sheets.googleapis.com}")
    private String urlHojas;
    @Value("${app.hoja-respuestas.url-permiso:https://oauth2.googleapis.com/token}")
    private String urlPermiso;

    private String permiso;
    private Instant permisoHasta = Instant.MIN;
    private String hojaLeida;
    private int ultimaFila;
    private Instant ultimaCompleta = Instant.MIN;

    private volatile LocalDateTime revisada;
    private volatile String error;

    public HojaRespuestasService(EncuestaServicioService encuestas, AuditoriaService auditoria, ObjectMapper json) {
        this.encuestas = encuestas;
        this.auditoria = auditoria;
        this.json = json;
    }

    public boolean configurada() {
        return !enlace.isBlank() && !credencial.isBlank();
    }

    /** Para el panel: si está conectada, cuándo se revisó y qué falló la última vez. */
    public Map<String, Object> estado() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("conectada", configurada());
        m.put("revisada", revisada);
        m.put("error", error);
        return m;
    }

    @Scheduled(initialDelayString = "${app.hoja-respuestas.espera-inicial-segundos:40}",
            fixedDelayString = "${app.hoja-respuestas.intervalo-segundos:600}", timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    void revisar() {
        if (!configurada()) return;
        // Aparte: la primera lectura es larga y no debe frenar el buzón ni las alertas
        Thread.startVirtualThread(() -> {
            try {
                sincronizar();
            } catch (RuntimeException e) {
                log.warn("No se pudieron traer las respuestas de la hoja de Google: {}", e.getMessage());
            }
        });
    }

    /** Lee lo nuevo de la hoja y lo guarda en el sistema. Al arrancar y una vez al día la recorre completa. */
    public synchronized Carga sincronizar() {
        if (!configurada()) throw new IllegalArgumentException("La hoja de Google aún no está conectada.");
        try {
            Carga c = traer();
            revisada = LocalDateTime.now();
            error = null;
            if (c.nuevas() > 0) {
                log.info("Entraron {} respuestas nuevas de la hoja de Google", c.nuevas());
                auditoria.registrar("ENCUESTA_SERVICIOS", "CARGA", "CARGA_ENCUESTAS_SERVICIOS", "GOOGLE_AUTOMATICO", null, null,
                        new CambiosAuditoria().dato("nuevas", c.nuevas()).dato("repetidas", c.repetidas()).dato("omitidas", c.omitidas()).json());
            }
            return c;
        } catch (RuntimeException e) {
            boolean clara = e instanceof IllegalArgumentException;
            if (!clara) log.error("Error al leer la hoja de Google", e);
            error = clara ? e.getMessage() : "No se pudo leer la hoja de Google. Se intentará de nuevo.";
            ultimaCompleta = Instant.MIN;
            throw clara ? e : new IllegalArgumentException(error);
        }
    }

    private Carga traer() {
        Matcher m = ENLACE.matcher(enlace);
        String id = m.find() ? m.group(1) : enlace.trim();
        if (!id.matches("[\\w-]{20,}")) throw new IllegalArgumentException("El enlace de la hoja de Google no es válido.");
        String libro = "/v4/spreadsheets/" + id;

        for (JsonNode h : consultar(libro + "?fields=" + codificar("sheets.properties(title,gridProperties.rowCount)")).path("sheets")) {
            String nombre = h.path("properties").path("title").asText();
            int filas = h.path("properties").path("gridProperties").path("rowCount").asInt();
            if (filas == 0) continue; // una pestaña que es solo una gráfica
            List<List<String>> primera = filas(libro, nombre, 1, 1);
            if (primera.isEmpty() || primera.get(0).stream().noneMatch(t -> t.trim().equalsIgnoreCase("Marca temporal"))) continue;

            boolean completa = !nombre.equals(hojaLeida) || ultimaFila > filas || ultimaCompleta.isBefore(Instant.now().minus(Duration.ofDays(1)));
            int desde = completa ? 2 : Math.max(2, ultimaFila - REPASO);
            int ultima = completa ? 1 : ultimaFila;
            int leidas = 0, nuevas = 0, repetidas = 0, omitidas = 0;
            for (; desde <= filas; desde += BLOQUE) {
                List<List<String>> bloque = filas(libro, nombre, desde, Math.min(filas, desde + BLOQUE - 1));
                if (bloque.isEmpty()) break;
                Carga c = encuestas.agregar(primera.get(0), bloque);
                leidas += c.leidas();
                nuevas += c.nuevas();
                repetidas += c.repetidas();
                omitidas += c.omitidas();
                ultima = Math.max(ultima, desde + bloque.size() - 1);
            }
            hojaLeida = nombre;
            ultimaFila = ultima;
            if (completa) ultimaCompleta = Instant.now();
            return new Carga(leidas, nuevas, repetidas, omitidas);
        }
        throw new IllegalArgumentException("Ninguna pestaña de la hoja tiene la columna «Marca temporal» en la primera fila.");
    }

    /** Las filas de una pestaña como textos, con los números y fechas sin formato, igual que en el Excel. */
    private List<List<String>> filas(String libro, String hoja, int desde, int hasta) {
        String rango = "'" + hoja.replace("'", "''") + "'!" + desde + ":" + hasta;
        JsonNode r = consultar(libro + "/values/" + codificar(rango) + "?valueRenderOption=UNFORMATTED_VALUE&dateTimeRenderOption=SERIAL_NUMBER");
        List<List<String>> lista = new ArrayList<>();
        for (JsonNode fila : r.path("values")) {
            List<String> textos = new ArrayList<>();
            for (JsonNode v : fila) textos.add(v.isNumber() ? new BigDecimal(v.asText()).stripTrailingZeros().toPlainString() : v.asText());
            lista.add(textos);
        }
        return lista;
    }

    /** La única forma de hablar con la hoja: consultar (GET). */
    private JsonNode consultar(String ruta) {
        HttpResponse<String> r = enviar(HttpRequest.newBuilder(URI.create(urlHojas + ruta)).header("Authorization", "Bearer " + permiso()).GET());
        if (r.statusCode() == 200) return leer(r.body());
        String detalle = leer(r.body()).path("error").path("message").asText();
        log.warn("Google respondió {} al leer la hoja: {}", r.statusCode(), detalle);
        throw new IllegalArgumentException(switch (r.statusCode()) {
            case 401 -> {
                permisoHasta = Instant.MIN;
                yield "Google no aceptó la credencial. Se intentará de nuevo.";
            }
            case 403 -> detalle.contains("has not been used") || detalle.contains("disabled")
                    ? "Falta activar «Google Sheets API» en el proyecto de Google donde se creó la credencial."
                    : "La hoja no está compartida con " + cuenta().path("client_email").asText() + ". Compártala con ese correo como «Lector».";
            case 404 -> "Google no encuentra la hoja: revise el enlace.";
            case 400 -> "Google no pudo leer la hoja. Debe ser una hoja de cálculo de Google, no un Excel guardado en Drive.";
            default -> "Google no respondió. Se intentará de nuevo.";
        });
    }

    /** Permiso temporal (una hora) de solo lectura, firmado con la credencial. */
    private String permiso() {
        if (Instant.now().isBefore(permisoHasta)) return permiso;
        JsonNode c = cuenta();
        String firma;
        try {
            byte[] clave = Base64.getMimeDecoder().decode(c.path("private_key").asText().replaceAll("-----[A-Z ]+-----", ""));
            firma = Jwts.builder().setIssuer(c.path("client_email").asText()).claim("scope", SOLO_LECTURA).setAudience(urlPermiso)
                    .setIssuedAt(new Date()).setExpiration(Date.from(Instant.now().plusSeconds(3600)))
                    .signWith(KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(clave)), SignatureAlgorithm.RS256).compact();
        } catch (java.security.GeneralSecurityException | RuntimeException e) {
            throw new IllegalArgumentException("El archivo de la credencial de Google no es válido. Debe ser el JSON de una cuenta de servicio.");
        }
        HttpResponse<String> r = enviar(HttpRequest.newBuilder(URI.create(urlPermiso)).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=" + codificar("urn:ietf:params:oauth:grant-type:jwt-bearer") + "&assertion=" + firma)));
        JsonNode dado = leer(r.body());
        if (r.statusCode() != 200 || dado.path("access_token").asText().isEmpty()) {
            log.warn("Google no dio el permiso ({}): {}", r.statusCode(), dado.path("error_description").asText());
            throw new IllegalArgumentException(r.statusCode() >= 500 ? "Google no respondió. Se intentará de nuevo."
                    : "Google no aceptó la credencial: puede estar borrada, o la hora de este equipo está mal.");
        }
        permiso = dado.path("access_token").asText();
        permisoHasta = Instant.now().plusSeconds(Math.max(0, dado.path("expires_in").asLong(3600) - 120));
        return permiso;
    }

    private JsonNode cuenta() {
        try {
            return json.readTree(Files.readString(Path.of(credencial.trim())));
        } catch (IOException | java.nio.file.InvalidPathException e) {
            throw new IllegalArgumentException("No se encuentra el archivo de la credencial de Google, o no se puede leer.");
        }
    }

    private HttpResponse<String> enviar(HttpRequest.Builder pedido) {
        try {
            return http.send(pedido.timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new IllegalArgumentException("No hay conexión con Google. Se intentará de nuevo.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalArgumentException("Se interrumpió la lectura de la hoja.");
        }
    }

    private JsonNode leer(String cuerpo) {
        try {
            return json.readTree(cuerpo);
        } catch (IOException e) {
            return json.createObjectNode();
        }
    }

    private static String codificar(String v) {
        return URLEncoder.encode(v, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
