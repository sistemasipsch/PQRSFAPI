package co.clinicalhouse.pqrsf.correo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** La petición a la IA, contra un servidor de mentira: nada sale a internet. */
@Timeout(30)
class ComprensionIaTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final CorreoEntrante correo = new CorreoEntrante("<1@x>", "marta@prueba.co", "Marta Rojas", "Mi mamá", LocalDateTime.now(), List.of(), false,
            "Se cayó de la cama y nadie vino", List.of(new CorreoEntrante.Anexo("foto.png", "image/png", new byte[]{1, 2})), List.of());

    @Test
    void enviaElCorreoConSusAdjuntosYLeeLaRespuesta() throws Exception {
        AtomicReference<JsonNode> pedido = new AtomicReference<>();
        String persona = "{\"primerNombre\":\"Rosa\",\"segundoNombre\":\"\",\"primerApellido\":\"Lima\",\"segundoApellido\":\"\","
                + "\"tipoDocumento\":\"Cédula de ciudadanía\",\"numeroDocumento\":\"43111222\",\"telefono\":\"12\",\"direccion\":\"\"}";
        String analisis = "{\"esPqrsf\":true,\"motivo\":\"Relata una caída\",\"tipo\":\"Queja\",\"descripcion\":\"Se cayó\",\"paciente\":" + persona
                + ",\"familiar\":" + persona + ",\"correoPaciente\":\"\",\"eps\":\"Sura\",\"regimen\":\"Contributivo\"}";
        HttpServer s = servidor(200, "{\"id\":\"msg_1\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-6\",\"content\":[{\"type\":\"text\",\"text\":"
                + JSON.writeValueAsString(analisis) + "}],\"stop_reason\":\"end_turn\",\"stop_sequence\":null,\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}", pedido);
        try {
            var a = new ComprensionIa(true, "clave", url(s)).analizar(correo, "").orElseThrow();
            assertThat(FormularioPqrsf.deIa(a)).containsEntry("tipoPeticion", "(Q) Queja").containsEntry("pacPrimerNombre", "Rosa")
                    .containsEntry("pacNumeroDocumento", "43111222").containsEntry("pacEntidad", "Sura")
                    .doesNotContainKeys("pacTelefono", "pacDireccion", "pacEmail"); // teléfono inválido y datos vacíos: no se usan
        } finally {
            s.stop(0);
        }
        assertThat(pedido.get().path("model").asText()).isEqualTo("claude-opus-5-6");
        assertThat(pedido.get().path("output_config").path("effort").asText()).isEqualTo("low");
        assertThat(pedido.get().path("output_config").path("format").path("schema").path("properties").has("paciente")).isTrue();
        assertThat(pedido.get().path("messages").get(0).path("content").get(0).path("type").asText()).isEqualTo("image");
        assertThat(pedido.get().path("messages").get(0).path("content").get(1).path("text").asText()).contains("nadie vino");
    }

    @Test
    void siFallaOEstaApagadaSigueSinElla() throws Exception {
        HttpServer s = servidor(400, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"x\"}}", new AtomicReference<>());
        try {
            assertThat(new ComprensionIa(true, "clave", url(s)).analizar(correo, "")).isEmpty();
        } finally {
            s.stop(0);
        }
        assertThat(new ComprensionIa(false, "clave", "").analizar(correo, "")).isEmpty();
        assertThat(new ComprensionIa(true, "", "").analizar(correo, "")).isEmpty();
    }

    private static String url(HttpServer s) {
        return "http://127.0.0.1:" + s.getAddress().getPort();
    }

    private static HttpServer servidor(int estado, String respuesta, AtomicReference<JsonNode> pedido) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", x -> {
            pedido.set(JSON.readTree(x.getRequestBody().readAllBytes()));
            byte[] b = respuesta.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(estado, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        return s;
    }
}
