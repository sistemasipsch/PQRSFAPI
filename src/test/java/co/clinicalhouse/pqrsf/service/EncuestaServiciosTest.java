package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.security.JwtTokenProvider;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Encuesta de satisfacción de servicios: carga del Excel de Google Forms, consulta por sede, Excel dinámico y tarjeta QR. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:servicios;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas", "logging.file.name=target/pruebas-servicios.log",
        "app.storage.upload-dir=target/adjuntos-servicios", "app.alertas.habilitadas=false", "app.mail.enabled=false", "app.correo-entrante.habilitado=false"})
@AutoConfigureMockMvc
class EncuestaServiciosTest {

    private static final String RUTA = "/api/encuestas-servicios";
    /** Los títulos del formulario, tal como los escribe Google. */
    private static final List<String> TITULOS = List.of("Marca temporal",
            "Responsable de aplicar encuesta de satisfacción (Nombre y Cargo profesionales de la IPS) (si el que realiza la encuesta es un paciente, escribir el nombre). ",
            "Nombre de la persona que recibe el servicio", "No. de Documento de identidad ", "Teléfono de contacto", "¿A que aseguradora pertenece?",
            "¿En qué sede recibió la atención?", "¿Qué servicio recibió por parte de la Clinical House?",
            "NOMBRE Y CARGO DEL PROFESIONAL QUE LO ATENDIÓ (OBSERVACIONES DE LA VALORACIÓN) ",
            "¿ Como califica la atención recibida por parte del personal asistencial?",
            "¿Como califica la oportunidad en la atención recibida? es decir, si los tiempos y continuidad del servicio fueron adecuados?",
            "¿Cómo califica los canales que tiene Clinical House para acceder a los servicios?        ",
            "¿Cómo califica su experiencia global respecto a los servicios de salud que ha recibido a través de Clinical House, teniendo en cuenta el trato y la calidad del servicio recibido por el personal que lo atendió?",
            "¿Según su experiencia de atención,  recomendaría los servicios de Clinical House a sus familiares y amigos?",
            "¿Qué servicio le gustaría que mejoremos? ¿Por qué ?  (Qué contribuyan al mejoramiento de los servicios de Clinical House) (Observaciones sobre el profesional)",
            "¿Qué espera encontrar y que más le gusta de la IPS CLINICAL HOUSE? (Atención, infraestructura, servicios, entre otros)");

    @Autowired UsuarioRepository usuarios;
    @Autowired PermisoService permisos;
    @Autowired JwtTokenProvider tokens;
    @Autowired JdbcTemplate bd;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mvc;

    private String jefe;

    @BeforeEach
    void preparar() {
        bd.update("DELETE FROM encuestas_servicios");
        jefe = sesion(PermisoService.JEFE_SIAU, List.of());
    }

    private String sesion(String rol, List<String> sedes) {
        Usuario u = new Usuario("Ana", UUID.randomUUID() + "@prueba.co", "x", rol, null);
        u.setSedes(sedes);
        usuarios.save(u);
        return "Bearer " + tokens.generarToken(u.getCorreo(), rol, u.getId());
    }

    private String rol(List<String> sedes, String... codigos) {
        String rol = permisos.guardarRol(null, "Rol " + UUID.randomUUID().toString().substring(0, 8), null, true, null, "a", null).getCodigo();
        permisos.guardar(rol, List.of(codigos));
        return sesion(rol, sedes);
    }

    private static Object[] fila(Object fecha, String documento, String sede, String profesional, String experiencia) {
        return new Object[]{fecha, "Laura", "Paciente Secreto", documento, "3001234567", "EPS SANITAS", sede, "PEDIATRÍA", profesional,
                "Muy buena", "Buena", "Muy Buena", experiencia, "Definitivamente SI", "Más <sillas> & agua", "=1+1 el trato"};
    }

    /** Un .xlsx mínimo: los textos van en la tabla común y los números como números, igual que los de Google. */
    private static MockMultipartFile libro(List<String> titulos, Object[]... filas) throws Exception {
        List<String> textos = new ArrayList<>();
        StringBuilder hoja = new StringBuilder("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        List<Object[]> todas = new ArrayList<>(List.of(filas));
        todas.add(0, titulos.toArray());
        for (int f = 0; f < todas.size(); f++) {
            hoja.append("<row r=\"").append(f + 1).append("\">");
            for (int c = 0; c < todas.get(f).length; c++) {
                Object v = todas.get(f)[c];
                String ref = "" + (char) ('A' + c) + (f + 1);
                if (v instanceof Number) hoja.append("<c r=\"").append(ref).append("\"><v>").append(v).append("</v></c>");
                else if (v != null) {
                    textos.add(v.toString().replace("&", "&amp;").replace("<", "&lt;"));
                    hoja.append("<c r=\"").append(ref).append("\" t=\"s\"><v>").append(textos.size() - 1).append("</v></c>");
                }
            }
            hoja.append("</row>");
        }
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            z.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            z.write(("<sst><si><t>" + String.join("</t></si><si><t>", textos) + "</t></si></sst>").getBytes(StandardCharsets.UTF_8));
            z.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            z.write(hoja.append("</sheetData></worksheet>").toString().getBytes(StandardCharsets.UTF_8));
        }
        return new MockMultipartFile("archivo", "respuestas.xlsx", null, b.toByteArray());
    }

    private MockHttpServletResponse subir(MockMultipartFile f, String sesion) throws Exception {
        return mvc.perform(multipart(RUTA + "/importar").file(f).header("Authorization", sesion)).andReturn().getResponse();
    }

    private MockHttpServletResponse pedir(String ruta, String sesion, String... parametros) throws Exception {
        MockHttpServletRequestBuilder p = get(RUTA + ruta).header("Authorization", sesion);
        for (int i = 0; i < parametros.length; i += 2) p.param(parametros[i], parametros[i + 1]);
        return mvc.perform(p).andReturn().getResponse();
    }

    private JsonNode leer(MockHttpServletResponse r) throws Exception {
        assertThat(r.getStatus()).as(r.getContentAsString()).isEqualTo(200);
        return json.readTree(r.getContentAsString(StandardCharsets.UTF_8));
    }

    private void cargarTres() throws Exception {
        leer(subir(libro(TITULOS,
                fila(46055.38888888889, "1090", "Sede Avenida Cero", "Dra. Ana Pérez", "Muy Buena"),
                fila(46056.5, "1091", "Sede Avenida Cero", "DRA ANA PEREZ.", "Mala"),
                fila("3/02/2026 23:59:59", "1092", "Sede Caobos 2", "", "Buena")), jefe));
    }

    @Test
    void alVolverASubirElExcelSoloEntranLasNuevas() throws Exception {
        Object[] una = fila(46055.38888888889, "1090", "Sede PAMI", "Dra. Ana", "Muy Buena");
        Object[] otra = fila(46056.5, "1091", "Sede PAMI", "Dra. Ana", "Mala");
        Object[] vacia = new Object[]{46057.5};
        JsonNode primera = leer(subir(libro(TITULOS, una, vacia), jefe));
        assertThat(primera.get("nuevas").asInt()).isEqualTo(1);
        assertThat(primera.get("omitidas").asInt()).isEqualTo(1);

        // Con las preguntas en otro orden también se reconoce
        List<String> alReves = new ArrayList<>(TITULOS);
        Collections.reverse(alReves);
        for (Object[] f : List.of(una, otra)) Collections.reverse(Arrays.asList(f));
        JsonNode segunda = leer(subir(libro(alReves, una, otra), jefe));
        assertThat(segunda.get("nuevas").asInt()).isEqualTo(1);
        assertThat(segunda.get("repetidas").asInt()).isEqualTo(1);
        assertThat(bd.queryForObject("SELECT MIN(fecha) FROM encuestas_servicios", java.sql.Timestamp.class).toLocalDateTime().toString()).isEqualTo("2026-02-02T09:20");
    }

    @Test
    void unArchivoQueNoEsLaEncuestaSeRechazaConUnaExplicacion() throws Exception {
        assertThat(subir(libro(List.of("Nombre", "Edad"), new Object[]{"Ana", 3}), jefe).getContentAsString(StandardCharsets.UTF_8)).contains("Marca temporal");
        assertThat(subir(libro(TITULOS.subList(0, 12)), jefe).getContentAsString(StandardCharsets.UTF_8)).contains("experiencia");
        MockHttpServletResponse r = subir(new MockMultipartFile("archivo", "a.xlsx", null, "hola".getBytes()), jefe);
        assertThat(r.getStatus()).isEqualTo(400);
        assertThat(r.getContentAsString(StandardCharsets.UTF_8)).contains("no es un Excel");
    }

    @Test
    void losReportesNoLlevanDatosPersonalesYRespetanLaSede() throws Exception {
        cargarTres();
        String texto = pedir("/datos", jefe).getContentAsString(StandardCharsets.UTF_8);
        assertThat(texto).doesNotContain("Secreto").doesNotContain("1090").doesNotContain("300123").doesNotContain("sillas");
        JsonNode d = json.readTree(texto);
        assertThat(d.get("total").asInt()).isEqualTo(3);
        // Las dos formas de escribir el nombre cuentan juntas; la vacía no tiene valor
        assertThat(d.at("/columnas/profesional/valores")).hasSize(1);
        assertThat(d.at("/columnas/profesional/filas/2").asInt()).isEqualTo(-1);
        assertThat(leer(pedir("/datos", jefe, "desde", "2026-02-03", "hasta", "2026-02-03")).get("total").asInt()).isEqualTo(2);

        String deUnaSede = rol(List.of("Av 0 IPS Clinical House"), "VER_SERVICIOS");
        assertThat(leer(pedir("/datos", deUnaSede)).get("total").asInt()).isEqualTo(2); // la encuesta la llama «Sede Avenida Cero»
        assertThat(leer(pedir("/estado", deUnaSede)).get("total").asInt()).isEqualTo(2);
        for (String ruta : List.of("/respuestas", "/excel", "/tarjeta")) assertThat(pedir(ruta, deUnaSede).getStatus()).isEqualTo(403);
        assertThat(subir(libro(TITULOS), deUnaSede).getStatus()).isEqualTo(403);
    }

    @Test
    void lasRespuestasSeBuscanYSeFiltran() throws Exception {
        cargarTres();
        JsonNode todas = leer(pedir("/respuestas", jefe));
        assertThat(todas.get("totalElements").asInt()).isEqualTo(3);
        assertThat(todas.at("/content/0/documento").asText()).isEqualTo("1092");
        assertThat(leer(pedir("/respuestas", jefe, "experiencia", "mala")).get("totalElements").asInt()).isEqualTo(1);
        assertThat(leer(pedir("/respuestas", jefe, "termino", "1091", "comentarios", "true")).get("totalElements").asInt()).isEqualTo(1);
        assertThat(leer(pedir("/respuestas", jefe, "termino", "%")).get("totalElements").asInt()).isZero();
        assertThat(leer(pedir("/respuestas", jefe, "profesional", "Sin dato")).get("totalElements").asInt()).isEqualTo(1);
    }

    @Test
    void elExcelDinamicoLlevaLosDatosFiltradosSinIdentificarPacientes() throws Exception {
        cargarTres();
        MockHttpServletResponse r = pedir("/excel", jefe, "sede", "Sede Avenida Cero");
        assertThat(r.getStatus()).isEqualTo(200);
        Map<String, String> partes = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(r.getContentAsByteArray()))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) partes.put(e.getName(), new String(z.readAllBytes(), StandardCharsets.UTF_8));
        }
        String hoja = partes.get("xl/worksheets/sheet4.xml");
        assertThat(hoja).contains("Más &lt;sillas&gt; &amp; agua").contains("=1+1 el trato").doesNotContain("Secreto").doesNotContain("1090").doesNotContain("<f>");
        assertThat(hoja.split("<row ")).hasSize(4); // el encabezado y dos respuestas
        assertThat(partes.get("xl/tables/table1.xml")).contains("ref=\"A1:W3\"").doesNotContain("A1:W21");
        assertThat(partes.get("xl/sharedStrings.xml")).contains("Encuesta de satisfacción de servicios").contains("sede: Sede Avenida Cero").doesNotContain("AVISO");
        assertThat(partes.get("xl/pivotCache/pivotCacheDefinition1.xml")).contains("refreshOnLoad=\"1\"").contains("name=\"Respuestas\"");
        assertThat(pedir("/excel", jefe, "sede", "No existe").getStatus()).isEqualTo(400);
    }

    @Test
    void laTarjetaGuardaElEnlaceYElDiseno() throws Exception {
        assertThat(leer(guardarTarjeta(null, "enlace", "https://forms.gle/abc", "titulo", "Opine", "qrX", "500")).get("qrX").asDouble()).isEqualTo(100);
        assertThat(guardarTarjeta(null, "enlace", "javascript:alert(1)").getStatus()).isEqualTo(400);
        assertThat(guardarTarjeta(new MockMultipartFile("imagen", "a.png", null, "<svg/>".getBytes()), "enlace", "https://forms.gle/abc").getStatus()).isEqualTo(400);

        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0};
        leer(guardarTarjeta(new MockMultipartFile("imagen", "a.png", null, png), "enlace", "https://forms.gle/abc", "ponerQr", "false"));
        assertThat(leer(pedir("/tarjeta", jefe)).get("imagen").asText()).startsWith("data:image/png;base64,");
        // Al quitar el diseño vuelve el del sistema, que siempre lleva el código
        JsonNode sinDiseno = leer(guardarTarjeta(null, "enlace", "https://forms.gle/abc", "quitarImagen", "true", "ponerQr", "false"));
        assertThat(sinDiseno.get("imagen").isNull()).isTrue();
        assertThat(sinDiseno.get("ponerQr").asBoolean()).isTrue();
        assertThat(pedir("/tarjeta", rol(List.of(), Permiso.VER_SERVICIOS.name(), Permiso.TARJETA_SERVICIOS.name())).getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse guardarTarjeta(MockMultipartFile imagen, String... parametros) throws Exception {
        var p = multipart(PUT, RUTA + "/tarjeta");
        if (imagen != null) p.file(imagen);
        for (int i = 0; i < parametros.length; i += 2) p.param(parametros[i], parametros[i + 1]);
        return mvc.perform(p.header("Authorization", jefe)).andReturn().getResponse();
    }
}
