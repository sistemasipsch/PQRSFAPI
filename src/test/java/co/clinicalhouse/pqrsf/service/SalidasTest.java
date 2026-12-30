package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.PqrsfStatusChangeDTO;
import co.clinicalhouse.pqrsf.dto.RespuestaCorreoDTO;
import co.clinicalhouse.pqrsf.dto.SolicitudInternaDTO;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.Sede;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.*;
import co.clinicalhouse.pqrsf.security.JwtTokenProvider;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.util.ConsecutivoAnual;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Las respuestas de PQRSF y reintegros y las solicitudes internas toman, en orden, el siguiente número de la misma cuenta. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:salidas;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas", "logging.file.name=target/pruebas-salidas.log",
        "app.storage.upload-dir=target/adjuntos-salidas", "app.alertas.habilitadas=false", "app.mail.enabled=false", "app.correo-entrante.habilitado=false"})
@AutoConfigureMockMvc
class SalidasTest {

    private static final AtomicInteger N = new AtomicInteger();

    @Autowired PqrsfService pqrsf;
    @Autowired ReintegroService reintegros;
    @Autowired SalidaService salidas;
    @Autowired SolucionService soluciones;
    @Autowired TrazaPqrsfRepository trazas;
    @Autowired ConsecutivoService consecutivos;
    @Autowired PqrsfRepository pqrsfs;
    @Autowired ReintegroRepository reintegroRepo;
    @Autowired SedeRepository sedes;
    @Autowired SalidaRepository repo;
    @Autowired UsuarioRepository usuarios;
    @Autowired PermisoService permisos;
    @Autowired JwtTokenProvider tokens;
    @Autowired MockMvc mvc;
    @MockBean EmailService correo;

    @BeforeEach
    void sedes() {
        for (String s : List.of("Norte", "Sur")) if (sedes.findByNombreIgnoreCase(s).isEmpty()) sedes.save(new Sede(s, null));
    }

    private Pqrsf nuevaPqrsf() {
        Pqrsf p = new Pqrsf();
        p.setConsecutivo("PQRSF-SAL-" + N.incrementAndGet());
        p.setFechaRecepcion(LocalDate.now());
        p.setSede("Norte");
        p.setFamPrimerApellido("Dato");
        p.setFamSegundoApellido("Dato");
        p.setFamPrimerNombre("Dato");
        p.setFamTipoDocumento("CC");
        p.setFamNumeroDocumento("Dato");
        p.setFamEmail("a@prueba.co");
        p.setFamDireccion("Dato");
        p.setFamTelefono("Dato");
        p.setPacPrimerApellido("Dato");
        p.setPacSegundoApellido("Dato");
        p.setPacPrimerNombre("Dato");
        p.setPacTipoDocumento("CC");
        p.setPacNumeroDocumento("Dato");
        p.setPacEmail("a@prueba.co");
        p.setPacDireccion("Dato");
        p.setPacTelefono("Dato");
        p.setPacRegimen("Dato");
        p.setPacEntidad("Dato");
        p.setPacPoblacion("Dato");
        p.setTipoSolicitud("(Q) Queja");
        p.setDescripcion("Dato");
        p.setMedioRespuesta("C");
        return pqrsfs.save(p);
    }

    private Reintegro nuevoReintegro() {
        Reintegro r = new Reintegro();
        r.setConsecutivo("REI-SAL-" + N.incrementAndGet());
        r.setFechaRecepcion(LocalDate.now());
        r.setFechaRadicacion(LocalDateTime.now());
        r.setSede("Norte");
        r.setPagadorNombre("Dato");
        r.setPagadorTipoDocumento("CC");
        r.setPagadorNumeroDocumento("Dato");
        r.setPagadorCorreo("a@prueba.co");
        r.setMotivo("Dato");
        r.setTitularNombre("Dato");
        r.setTitularTipoDocumento("CC");
        r.setTitularNumeroDocumento("Dato");
        r.setBanco("Dato");
        r.setTipoCuenta("Ahorros");
        r.setNumeroCuenta("Dato");
        return reintegroRepo.save(r);
    }

    private static SolicitudInternaDTO interna() {
        SolicitudInternaDTO d = new SolicitudInternaDTO();
        d.setSede("Norte");
        d.setEntidad("Nueva EPS");
        d.setCorreoDestino("uno@eps.co; Dos@eps.co");
        d.setAsunto("Solicitud de soportes");
        d.setMensaje("Solicitamos los soportes del paciente.");
        return d;
    }

    private String cerrar(Pqrsf p, String estado) {
        PqrsfStatusChangeDTO d = new PqrsfStatusChangeDTO();
        d.setNuevoEstado(estado);
        d.setObservacion("Se revisó el caso");
        return pqrsf.cambiarEstado(p.getId(), d, "ana@prueba.co", null, null).getConsecutivoRespuesta();
    }

    private String enviar() {
        return salidas.enviarInterna(interna(), null, "ana@prueba.co", null, null).consecutivo();
    }

    private String proximo() {
        return consecutivos.listar().stream().filter(s -> s.base().equals("CH")).findFirst().orElseThrow().siguiente();
    }

    private static String mas(String consecutivo, int n) {
        int i = consecutivo.lastIndexOf('-') + 1;
        return consecutivo.substring(0, i) + String.format("%04d", Integer.parseInt(consecutivo.substring(i)) + n);
    }

    @Test
    void compartenLaCuentaEnElOrdenEnQueSalen() {
        String primero = proximo();
        assertThat(primero).matches("CH-" + ConsecutivoAnual.anioActual(Clock.systemUTC()) + "-\\d{4}");
        Pqrsf p = nuevaPqrsf();
        assertThat(cerrar(p, "en proceso")).isNull(); // solo la solución gasta número
        assertThat(cerrar(p, "solucionado")).isEqualTo(primero);
        assertThat(enviar()).isEqualTo(mas(primero, 1));
        var r = reintegros.cambiarEstado(nuevoReintegro().getId(), "solucionado", null, "ana@prueba.co", null, null);
        assertThat(r.consecutivoRespuesta()).isEqualTo(mas(primero, 2));
        assertThat(cerrar(nuevaPqrsf(), "solucionado")).isEqualTo(mas(primero, 3));
        assertThat(proximo()).isEqualTo(mas(primero, 4));
        assertThat(pqrsf.obtenerPorId(p.getId(), "ana@prueba.co", null).getConsecutivoRespuesta()).isEqualTo(primero);
        assertThat(repo.findAll()).filteredOn(s -> primero.equals(s.getConsecutivo())).singleElement()
                .satisfies(s -> assertThat(s.getRadicado()).isEqualTo(p.getConsecutivo()));
    }

    @Test
    void siElCorreoFallaNoSeGastaElNumeroYLaSegundaRespuestaRepiteElSuyo() {
        String libre = proximo();
        when(correo.enviarSolicitudInterna(any(), any())).thenThrow(new IllegalStateException("sin conexión"));
        assertThatThrownBy(this::enviar).hasMessage("sin conexión");
        assertThat(proximo()).isEqualTo(libre);

        Pqrsf p = nuevaPqrsf();
        RespuestaCorreoDTO d = new RespuestaCorreoDTO();
        d.setCorreoDestino("a@prueba.co");
        d.setAsunto("Respuesta");
        d.setMensaje("Le damos respuesta a su queja.");
        // Responder sin solucionar no toma número
        assertThat(pqrsf.responderPorCorreo(p.getId(), d, null, "ana@prueba.co", null, null).getConsecutivoRespuesta()).isNull();
        d.setMarcarSolucionado(true);
        when(correo.enviarRespuestaCiudadano(any(), any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("sin conexión"));
        assertThatThrownBy(() -> pqrsf.responderPorCorreo(p.getId(), d, null, "ana@prueba.co", null, null)).hasMessage("sin conexión");
        assertThat(pqrsfs.findById(p.getId()).orElseThrow().getConsecutivoRespuesta()).isNull();
        assertThat(proximo()).isEqualTo(libre);

        org.mockito.Mockito.reset(correo);
        when(correo.enviarRespuestaCiudadano(any(), any(), any(), any(), any(), any())).thenAnswer(i -> {
            assertThat(((Pqrsf) i.getArgument(0)).getConsecutivoRespuesta()).isEqualTo(libre); // el número va en el correo
            return true;
        });
        for (int i = 0; i < 2; i++) assertThat(pqrsf.responderPorCorreo(p.getId(), d, null, "ana@prueba.co", null, null).getConsecutivoRespuesta()).isEqualTo(libre);
        assertThat(proximo()).isEqualTo(mas(libre, 1));
    }

    /** La pestaña «Solución»: mensaje completo, cada respuesta con sus archivos y lo que se guardaba antes solo en la trazabilidad. */
    @Test
    void laSolucionMuestraTodoLoQueSeRespondio() {
        when(correo.enviarRespuestaCiudadano(any(), any(), any(), any(), any(), any())).thenReturn(true);
        Pqrsf p = nuevaPqrsf();
        assertThat(soluciones.dePqrsf(p.getId(), true).respuestas()).isEmpty();
        String largo = "Le informamos lo siguiente. ".repeat(40).trim();
        RespuestaCorreoDTO d = new RespuestaCorreoDTO();
        d.setCorreoDestino("a@prueba.co");
        d.setAsunto("Respuesta | con barra");
        d.setMensaje(largo);
        d.setMarcarSolucionado(true);
        pqrsf.responderPorCorreo(p.getId(), d, List.of(pdf("uno.pdf")), "ana@prueba.co", null, null);
        d.setMensaje("Le ampliamos la respuesta anterior.");
        pqrsf.responderPorCorreo(p.getId(), d, List.of(pdf("dos.pdf")), "ana@prueba.co", null, null);
        var s = soluciones.dePqrsf(p.getId(), true);
        assertThat(s.consecutivoRespuesta()).isNotNull();
        assertThat(s.fecha()).isNotNull();
        assertThat(s.solucionadaPor()).isEqualTo("ana@prueba.co");
        assertThat(s.respuestas()).hasSize(2);
        assertThat(s.respuestas().get(0).mensaje()).isEqualTo(largo);
        assertThat(s.respuestas().get(0).asunto()).isEqualTo("Respuesta | con barra");
        assertThat(s.respuestas()).extracting(r -> r.archivos().get(0).nombreOriginal()).containsExactly("uno.pdf", "dos.pdf");
        assertThat(s.respuestas()).extracting(r -> r.cierre()).containsExactly(true, false);
        assertThat(soluciones.dePqrsf(p.getId(), false).respuestas().get(0).archivos()).isEmpty();

        // Cerrada desde la bandeja, sin correo
        Pqrsf sinCorreo = nuevaPqrsf();
        cerrar(sinCorreo, "solucionado");
        assertThat(soluciones.dePqrsf(sinCorreo.getId(), true).respuestas()).singleElement().satisfies(r -> {
            assertThat(r.mensaje()).isNull();
            assertThat(r.nota()).isEqualTo("Se revisó el caso");
        });

        // Respondida antes de v24
        Pqrsf antes = nuevaPqrsf();
        trazas.save(new co.clinicalhouse.pqrsf.model.TrazaPqrsf(antes, "radicado", "solucionado", "Respuesta enviada por correo a b@prueba.co | Consecutivo de respuesta: CH-2026-0002"
                + " | Asunto: Respuesta a su solicitud | Archivos enviados: a.pdf, b.pdf | Buenos días.\n\nQuedó resuelto.", "ana@prueba.co"));
        assertThat(soluciones.dePqrsf(antes.getId(), true).respuestas()).singleElement().satisfies(r -> {
            assertThat(r.correoDestino()).isEqualTo("b@prueba.co");
            assertThat(r.asunto()).isEqualTo("Respuesta a su solicitud");
            assertThat(r.mensaje()).isEqualTo("Buenos días.\n\nQuedó resuelto.");
        });
    }

    @Test
    void elReenvioDelAvisoQuedaEnLaTrazabilidadSoloSiSalio() {
        Reintegro r = nuevoReintegro();
        when(correo.reenviarAvisoReintegro(any())).thenThrow(new IllegalStateException("sin conexión"));
        assertThatThrownBy(() -> reintegros.reenviarAviso(r.getId(), "ana@prueba.co", null, null)).hasMessage("sin conexión");
        assertThat(reintegros.detalle(r.getId(), "ana@prueba.co", null).trazas()).noneMatch(t -> String.valueOf(t.observacion()).contains("reenviado"));

        reset(correo);
        when(correo.reenviarAvisoReintegro(any())).thenReturn(new EmailService.Reenvio("jefe@prueba.co", 3, List.of()));
        assertThat(reintegros.reenviarAviso(r.getId(), "ana@prueba.co", null, null)).isEqualTo("Correo reenviado a jefe@prueba.co con 3 archivos.");
        assertThat(reintegros.detalle(r.getId(), "ana@prueba.co", null).trazas()).anyMatch(t -> String.valueOf(t.observacion()).contains("reenviado a jefe@prueba.co"));

        Long p = pqrsfs.save(nuevaPqrsf()).getId();
        when(correo.reenviarAvisoPqrsf(any())).thenReturn(new EmailService.Reenvio("jefe@prueba.co", 1, List.of("foto.jpg")));
        assertThat(pqrsf.reenviarAviso(p, "ana@prueba.co", null, null)).isEqualTo("Correo reenviado a jefe@prueba.co con 1 archivo. No se pudieron incluir: foto.jpg.");
        assertThat(pqrsf.obtenerPorId(p, "ana@prueba.co", null).getTrazas()).anyMatch(t -> String.valueOf(t.getObservacion()).contains("reenviado a jefe@prueba.co"));
    }

    @Test
    void elReintegroSeSolucionaConRespuestaYArchivos() {
        Reintegro r = nuevoReintegro();
        String libre = proximo();
        when(correo.enviarSolucionReintegro(any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("sin conexión"));
        assertThatThrownBy(() -> reintegros.solucionar(r.getId(), "Su reintegro fue pagado.", List.of(pdf("pago.pdf")), "ana@prueba.co", null, null)).hasMessage("sin conexión");
        assertThat(proximo()).isEqualTo(libre);
        assertThat(soluciones.deReintegro(r.getId(), true).respuestas()).isEmpty();
        assertThatThrownBy(() -> reintegros.solucionar(r.getId(), "  corto ", null, "ana@prueba.co", null, null)).hasMessageContaining("Escriba la respuesta");

        org.mockito.Mockito.reset(correo);
        var act = reintegros.solucionar(r.getId(), "Su reintegro fue pagado.", List.of(pdf("pago.pdf")), "ana@prueba.co", null, null);
        assertThat(act.estado()).isEqualTo("solucionado");
        assertThat(act.consecutivoRespuesta()).isEqualTo(libre);
        var s = soluciones.deReintegro(r.getId(), true);
        assertThat(s.respuestas()).singleElement().satisfies(x -> {
            assertThat(x.mensaje()).isEqualTo("Su reintegro fue pagado.");
            assertThat(x.correoDestino()).isEqualTo("a@prueba.co");
            assertThat(x.archivos()).singleElement().satisfies(a -> assertThat(a.nombreOriginal()).isEqualTo("pago.pdf"));
        });
        assertThatThrownBy(() -> reintegros.solucionar(r.getId(), "Otra vez la respuesta.", null, "ana@prueba.co", null, null)).hasMessageContaining("ya está solucionada");
    }

    private static MockMultipartFile pdf(String nombre) {
        return new MockMultipartFile("archivos", nombre, "application/pdf", "%PDF-1.4 prueba".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void variasSalidasALaVezNoRepitenNumero() throws Exception {
        String primero = proximo();
        List<Pqrsf> solicitudes = List.of(nuevaPqrsf(), nuevaPqrsf(), nuevaPqrsf());
        List<Callable<String>> tareas = new java.util.ArrayList<>();
        for (Pqrsf p : solicitudes) {
            tareas.add(() -> cerrar(p, "solucionado"));
            tareas.add(this::enviar);
        }
        var hilos = Executors.newFixedThreadPool(6);
        try {
            List<String> salieron = new java.util.ArrayList<>();
            for (var f : hilos.invokeAll(tareas)) salieron.add(f.get());
            assertThat(salieron).containsExactlyInAnyOrder(primero, mas(primero, 1), mas(primero, 2), mas(primero, 3), mas(primero, 4), mas(primero, 5));
        } finally {
            hilos.shutdown();
        }
    }

    private MockHttpServletResponse pedir(String nombre, MockHttpServletRequestBuilder ruta, Permiso... con) throws Exception {
        String correoU = nombre + "@prueba.co";
        Usuario u = usuarios.findByCorreo(correoU).orElse(null);
        if (u == null) {
            String rol = permisos.guardarRol(null, "Rol " + nombre, null, true, null, "a", null).getCodigo();
            permisos.guardar(rol, List.of(con).stream().map(Enum::name).toList());
            u = new Usuario();
            u.setNombre(nombre);
            u.setCorreo(correoU);
            u.setPassword("x");
            u.setRol(rol);
            u.setActivo(true);
            u.setSedes(List.of("Norte"));
            u = usuarios.save(u);
        }
        return mvc.perform(ruta.header("Authorization", "Bearer " + tokens.generarToken(correoU, u.getRol(), u.getId()))).andReturn().getResponse();
    }

    private static MockHttpServletRequestBuilder formulario(String sede, String destino) {
        return multipart("/api/internas").file(new MockMultipartFile("archivos", "oficio.pdf", "application/pdf", "%PDF-1.4 prueba".getBytes(StandardCharsets.UTF_8)))
                .param("sede", sede).param("entidad", "Nueva EPS").param("correoDestino", destino).param("copia", "").param("asunto", "Soportes").param("mensaje", "Texto reservado del oficio").param("serie", "");
    }

    @Test
    void cadaAccionPideSuPermisoYSuSede() throws Exception {
        Permiso[] crea = {Permiso.LISTAR_INTERNAS, Permiso.CREAR_INTERNAS};
        assertThat(pedir("lista", formulario("Norte", "a@eps.co"), Permiso.LISTAR_INTERNAS).getStatus()).isEqualTo(403);
        assertThat(pedir("crea", formulario("Sur", "a@eps.co"), crea).getStatus()).isEqualTo(403);
        assertThat(pedir("crea", formulario("Norte", "sin-arroba")).getStatus()).isEqualTo(400);
        assertThat(pedir("crea", formulario("", "a@eps.co")).getStatus()).isEqualTo(400);
        var creada = pedir("crea", formulario("Norte", "a@eps.co"));
        assertThat(creada.getStatus()).isEqualTo(201);
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(creada.getContentAsString(StandardCharsets.UTF_8));
        String ruta = "/api/internas/" + json.get("id").asLong(), archivo = "/api/files/" + json.get("adjuntos").get(0).get("nombreAlmacenado").asText();
        String respuesta = cerrar(nuevaPqrsf(), "solucionado");

        // La lista no trae el contenido ni, sin el permiso del registro, los consecutivos de las respuestas
        assertThat(pedir("lista", get("/api/internas")).getContentAsString()).contains(json.get("consecutivo").asText()).doesNotContain("Texto reservado", respuesta);
        for (String tipo : List.of("TODAS", "PQRSF", "otro")) assertThat(pedir("lista", get("/api/internas?tipo=" + tipo)).getStatus()).as(tipo).isEqualTo(403);
        assertThat(pedir("lista", get(ruta)).getStatus()).isEqualTo(403);
        assertThat(pedir("lista", get("/api/internas/exportar")).getStatus()).isEqualTo(403);
        assertThat(pedir("registro", get("/api/internas?tipo=TODAS&termino=" + respuesta), Permiso.LISTAR_INTERNAS, Permiso.REGISTRO_INTERNAS).getContentAsString()).contains(respuesta);

        assertThat(pedir("abre", get(ruta), Permiso.LISTAR_INTERNAS, Permiso.DETALLE_INTERNAS).getContentAsString()).contains("Texto reservado").doesNotContain("oficio.pdf");
        assertThat(pedir("abre", get(archivo)).getStatus()).isEqualTo(403);
        Permiso[] ve = {Permiso.LISTAR_INTERNAS, Permiso.DETALLE_INTERNAS, Permiso.ADJUNTOS_INTERNAS};
        assertThat(pedir("ve", get(archivo), ve).getStatus()).isEqualTo(200);
        assertThat(pedir("ve", get(archivo + "?descargar=true")).getStatus()).isEqualTo(403);
    }
}
