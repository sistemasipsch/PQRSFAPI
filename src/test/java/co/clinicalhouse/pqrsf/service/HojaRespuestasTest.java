package co.clinicalhouse.pqrsf.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Las respuestas que llegan de la hoja de Google, con un Google de mentira que anota todo lo que se le pide. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:hoja;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas", "logging.file.name=target/pruebas-hoja.log",
        "app.storage.upload-dir=target/adjuntos-hoja", "app.alertas.habilitadas=false", "app.mail.enabled=false", "app.correo-entrante.habilitado=false",
        "app.hoja-respuestas.enlace=https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz012345/edit?gid=0#gid=0",
        "app.hoja-respuestas.espera-inicial-segundos=86400"})
class HojaRespuestasTest {

    private static final List<Object> TITULOS = List.of("Marca temporal", "Responsable de aplicar encuesta", "Nombre de la persona que recibe el servicio",
            "No. de Documento de identidad", "Teléfono de contacto", "¿A que aseguradora pertenece?", "¿En qué sede recibió la atención?",
            "¿Qué servicio recibió?", "NOMBRE Y CARGO DEL PROFESIONAL QUE LO ATENDIÓ", "¿Como califica la atención recibida por parte del personal asistencial?",
            "¿Como califica la oportunidad en la atención recibida?", "¿Cómo califica los canales que tiene Clinical House?",
            "¿Cómo califica su experiencia global?", "¿recomendaría los servicios de Clinical House?", "¿Qué servicio le gustaría que mejoremos?",
            "¿Qué espera encontrar y que más le gusta?");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<List<Object>> HOJA = new CopyOnWriteArrayList<>();
    /** «GET /v4/…» de cada petición a la hoja. */
    private static final List<String> PEDIDOS = new CopyOnWriteArrayList<>();
    private static final List<String> FIRMAS = new CopyOnWriteArrayList<>();
    private static volatile int estado = 200;
    private static HttpServer google;
    private static KeyPair claves;

    @Autowired HojaRespuestasService hoja;
    @Autowired EncuestaServicioService encuestas;
    @Autowired JdbcTemplate bd;

    @DynamicPropertySource
    static void google(DynamicPropertyRegistry r) throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        claves = g.generateKeyPair();
        Path credencial = Files.createDirectories(Path.of("target")).resolve("credencial-prueba.json");
        Files.writeString(credencial, JSON.writeValueAsString(Map.of("client_email", "lector@prueba.iam.gserviceaccount.com", "private_key",
                "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(claves.getPrivate().getEncoded()) + "\n-----END PRIVATE KEY-----\n")));
        google = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        google.createContext("/", x -> {
            String ruta = URLDecoder.decode(x.getRequestURI().getRawPath(), StandardCharsets.UTF_8);
            Object cuerpo;
            int codigo = 200;
            if (ruta.equals("/token")) {
                FIRMAS.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).replaceFirst(".*assertion=", ""));
                cuerpo = Map.of("access_token", "permiso", "expires_in", 3600);
            } else {
                PEDIDOS.add(x.getRequestMethod() + " " + ruta);
                codigo = estado;
                Matcher m = Pattern.compile("'Respuestas de formulario 1'!(\\d+):(\\d+)$").matcher(ruta);
                if (codigo != 200) cuerpo = Map.of("error", Map.of("message", "The caller does not have permission"));
                else if (m.find()) cuerpo = Map.of("values", HOJA.subList(Math.min(HOJA.size(), Integer.parseInt(m.group(1)) - 1), Math.min(HOJA.size(), Integer.parseInt(m.group(2)))));
                else cuerpo = Map.of("sheets", List.of(Map.of("properties", Map.of("title", "Respuestas de formulario 1", "gridProperties", Map.of("rowCount", HOJA.size() + 100)))));
            }
            byte[] b = JSON.writeValueAsBytes(cuerpo);
            x.sendResponseHeaders(codigo, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        google.start();
        String url = "http://127.0.0.1:" + google.getAddress().getPort();
        r.add("app.hoja-respuestas.url-hojas", () -> url);
        r.add("app.hoja-respuestas.url-permiso", () -> url + "/token");
        r.add("app.hoja-respuestas.credencial", credencial::toString);
    }

    @AfterAll
    static void apagar() { google.stop(0); }

    @BeforeEach
    void preparar() {
        bd.update("DELETE FROM encuestas_servicios");
        HOJA.clear();
        HOJA.add(TITULOS);
        estado = 200;
        PEDIDOS.clear();
    }

    private static List<Object> fila(Object fecha, Object documento) {
        return List.of(fecha, "Laura", "Paciente", documento, 3001234567L, "EPS SANITAS", "Sede PAMI", "PEDIATRÍA", "Dra. Ana", "Buena", "Buena", "Buena",
                "Muy Buena", "Definitivamente SI", "", "El trato");
    }

    private int guardadas() { return bd.queryForObject("SELECT COUNT(*) FROM encuestas_servicios", Integer.class); }

    @Test
    void entranLasNuevasYLaHojaSoloSeLee() {
        // Dos ya habían entrado con el Excel: ahí los números llegan como texto
        List<String> titulos = TITULOS.stream().map(Object::toString).toList();
        encuestas.agregar(titulos, List.of(fila("46055.38888888889", "1090").stream().map(Object::toString).toList(),
                fila("46056.5", "12345678901").stream().map(Object::toString).toList()));
        HOJA.add(fila(46055.38888888889, 1090));
        HOJA.add(fila(46056.5, 12345678901d));
        HOJA.add(fila(46057.25, "1092"));
        var c = hoja.sincronizar();
        assertThat(c.nuevas()).isEqualTo(1);
        assertThat(c.repetidas()).isEqualTo(2);
        assertThat(hoja.sincronizar().nuevas()).isZero();
        HOJA.add(fila(46058.25, 1093));
        assertThat(hoja.sincronizar().nuevas()).isEqualTo(1);
        assertThat(guardadas()).isEqualTo(4);
        assertThat(hoja.estado()).containsEntry("conectada", true).containsEntry("error", null);

        // Lo importante: a la hoja solo se le consulta, y con el permiso de solo lectura
        assertThat(PEDIDOS).isNotEmpty().allMatch(p -> p.startsWith("GET /v4/spreadsheets/1AbCdEfGhIjKlMnOpQrStUvWxYz012345"));
        var firma = Jwts.parserBuilder().setSigningKey(claves.getPublic()).build().parseClaimsJws(FIRMAS.get(0)).getBody();
        assertThat(firma.get("scope")).isEqualTo("https://www.googleapis.com/auth/spreadsheets.readonly");
        assertThat(firma.getIssuer()).isEqualTo("lector@prueba.iam.gserviceaccount.com");
    }

    @Test
    void siNoEstaCompartidaDiceConQuienCompartirla() {
        estado = 403;
        assertThatThrownBy(() -> hoja.sincronizar()).hasMessageContaining("lector@prueba.iam.gserviceaccount.com").hasMessageContaining("Lector");
        assertThat((String) hoja.estado().get("error")).contains("no está compartida");
        estado = 200;
        hoja.sincronizar();
        assertThat(hoja.estado().get("error")).isNull();
    }

    @Test
    void unaHojaLargaSeLeePorPartesYNoSeDuplicaLoAntiguo() {
        for (int i = 0; i < 5200; i++) HOJA.add(fila(46000 + i / 100.0, 1000 + i));
        assertThat(hoja.sincronizar().nuevas()).isEqualTo(5200);
        PEDIDOS.clear();
        HOJA.add(fila(46100.5, 9999));
        assertThat(hoja.sincronizar().nuevas()).isEqualTo(1);
        assertThat(PEDIDOS).last().asString().contains("!5151:"); // solo el final, no otra vez las cinco mil
        // Si lo antiguo de pronto parece nuevo, no se carga
        List<String> titulos = TITULOS.stream().map(Object::toString).toList();
        List<List<String>> raras = new ArrayList<>();
        for (int i = 0; i < 300; i++) raras.add(fila(46000 + i / 100.0, "X" + i).stream().map(Object::toString).toList());
        assertThatThrownBy(() -> encuestas.agregar(titulos, raras)).hasMessageContaining("Para no duplicarlas");
        assertThat(guardadas()).isEqualTo(5201);
    }
}
