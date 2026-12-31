package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.dto.TutelaDatosDTO;
import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.model.Sede;
import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.*;
import co.clinicalhouse.pqrsf.security.JwtTokenProvider;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.AlertasTutelasService;
import co.clinicalhouse.pqrsf.service.ConsecutivoService;
import co.clinicalhouse.pqrsf.service.NotificacionesService;
import co.clinicalhouse.pqrsf.service.SolucionService;
import co.clinicalhouse.pqrsf.service.TipoTutelaService;
import co.clinicalhouse.pqrsf.service.TutelaService;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Tutelas y entes de control de punta a punta: del buzón o del correo pegado hasta la respuesta, con correo y base de datos de mentira. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:tutelas;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas",
        "logging.file.name=target/pruebas-tutelas.log", "app.storage.upload-dir=target/adjuntos-tutelas", "app.alertas.habilitadas=false",
        "spring.mail.host=127.0.0.1", "spring.mail.username=sistema@prueba.co", "spring.mail.password=clave",
        "spring.mail.properties.mail.smtp.starttls.enable=false", "spring.mail.properties.mail.smtp.starttls.required=false",
        "app.mail.enabled=true", "app.mail.from=sistema@prueba.co", "app.mail.siau-chief-email=jefe@prueba.co",
        "app.correo-entrante.habilitado=true", "app.correo-entrante.protocolo=imap", "app.correo-entrante.host=127.0.0.1",
        "app.correo-entrante.usuario=jefe@prueba.co", "app.correo-entrante.clave=clave", "app.correo-entrante.remitentes=marta@prueba.co, @gov.co",
        "app.correo-entrante.palabras=queja,reclamo,petición,pqrs,tutela", "app.correo-entrante.espera-inicial-segundos=86400"})
@AutoConfigureMockMvc
@Timeout(60)
class TutelasTest {

    @RegisterExtension
    static final GreenMailExtension CORREO = new GreenMailExtension(new ServerSetup[]{ServerSetupTest.SMTP, ServerSetupTest.IMAP})
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("jefe@prueba.co", "clave").withUser("sistema@prueba.co", "clave")
                    .withUser("j02cm@cendoj.ramajudicial.gov.co", "clave")).withPerMethodLifecycle(false);

    @DynamicPropertySource
    static void puertos(DynamicPropertyRegistry r) {
        r.add("spring.mail.port", ServerSetupTest.SMTP::getPort);
        r.add("app.correo-entrante.puerto", ServerSetupTest.IMAP::getPort);
    }

    private static final String JUEZ = "j02cm@cendoj.ramajudicial.gov.co";
    private static final String AA = String.format("%02d", Year.now(ZoneId.of("America/Bogota")).getValue() % 100);
    private static final String COMPLETO = """
            Se notifica el auto admisorio de la tutela.
            Radicado: 54001-41-05-002-2026-%s-00
            Accionante: María Fernanda Pérez Niño C.C. 1.090.456.789
            Accionado: IPS Clinical House
            Se concede el término de dos (2) días para rendir informe.
            """;

    @Autowired BuzonCorreoService buzon;
    @Autowired RadicacionCorreoService pqrsfPorCorreo;
    @Autowired co.clinicalhouse.pqrsf.service.PqrsfService pqrsfServicio;
    @Autowired RadicacionTutelas correos;
    @Autowired TutelaService servicio;
    @Autowired TutelaRepository tutelas;
    @Autowired TipoTutelaRepository tipos;
    @Autowired TipoTutelaService catalogo;
    @Autowired PqrsfRepository pqrsf;
    @Autowired SolicitudCorreoRepository esperaPqrsf;
    @Autowired CorreoRevisadoRepository revisados;
    @Autowired SedeRepository sedes;
    @Autowired UsuarioRepository usuarios;
    @Autowired SolucionService soluciones;
    @Autowired AlertasTutelasService alertas;
    @Autowired NotificacionesService notificaciones;
    @Autowired ConsecutivoService consecutivos;
    @Autowired PermisoService permisos;
    @Autowired PermisoRolRepository permisosRol;
    @Autowired JwtTokenProvider tokens;
    @Autowired JdbcTemplate bd;
    @Autowired MockMvc mvc;

    /** Correos de las pruebas anteriores: los números se repiten porque la tabla se vacía. */
    private final java.util.Set<String> anteriores = new java.util.HashSet<>();

    @BeforeEach
    void alDia() throws Exception {
        buzon.revisar();
        for (MimeMessage m : CORREO.getReceivedMessages()) anteriores.add(m.getMessageID());
        tutelas.deleteAll();
        esperaPqrsf.deleteAll();
        revisados.deleteAll();
        for (String s : List.of("Norte", "Sur")) if (sedes.findByNombreIgnoreCase(s).isEmpty()) sedes.save(new Sede(s, null));
    }

    private void llega(String de, String asunto, String texto, Map<String, String> encabezados, Map<String, byte[]> anexos) throws Exception {
        MimeMessage m = new MimeMessage(CORREO.getSmtp().createSession());
        MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
        h.setFrom(new InternetAddress(de, de.contains("ramajudicial") ? "Juzgado 02 Civil Municipal - Cúcuta" : "Marta"));
        h.setTo("jefe@prueba.co");
        h.setSubject(asunto);
        h.setText(texto);
        for (var a : anexos.entrySet()) h.addAttachment(a.getKey(), new ByteArrayResource(a.getValue()));
        for (var e : encabezados.entrySet()) m.setHeader(e.getKey(), e.getValue());
        jakarta.mail.Transport.send(m);
        buzon.revisar();
    }

    private long enviados(String a, String enAsunto) throws Exception {
        return enviados(a, enAsunto, 1);
    }

    /** Salen en segundo plano: espera hasta que estén los esperados. */
    private long enviados(String a, String enAsunto, int esperados) throws Exception {
        for (int i = 0; ; i++) {
            long n = Arrays.stream(CORREO.getReceivedMessages()).filter(m -> {
                try {
                    return !anteriores.contains(m.getMessageID()) && m.getAllRecipients()[0].toString().equals(a) && m.getSubject().contains(enAsunto) && m.getFrom()[0].toString().contains("sistema@");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).count();
            if (n >= esperados || i > 30) return n;
            Thread.sleep(100);
        }
    }

    private Long tipo(String nombre) {
        return tipos.findByNombreIgnoreCase(nombre).orElseThrow().getId();
    }

    private TutelaDatosDTO datos(String proceso, String sede) {
        return new TutelaDatosDTO(tipo("Acción de tutela"), proceso, "Juzgado Primero Civil", JUEZ, "Ana Ruiz", null, null, null, null, "Tutela",
                null, null, LocalDateTime.now().minusHours(1), 24, TipoTutela.HORAS, null, sede, null);
    }

    private TutelaResponseDTO radicar(String proceso, String sede) {
        return servicio.crear(datos(proceso, sede), null, null, true, null, "jefe@prueba.co", null, null);
    }

    @Test
    void elBuzonRadicaSolaLaQueVieneCompleta() throws Exception {
        llega(JUEZ, "Notificación tutela", COMPLETO.formatted("00101"), Map.of(), Map.of("Auto admisorio.pdf", "%PDF-1.4 no se lee".getBytes(), "expediente.zip", new byte[]{1}));
        assertThat(tutelas.findAll()).singleElement().satisfies(t -> {
            assertThat(t.getConsecutivo()).matches("TUT-CH-\\d{5}-" + AA);
            assertThat(t.getEstado()).isEqualTo("radicado");
            assertThat(t.getTipo().getNombre()).isEqualTo("Acción de tutela");
            assertThat(t.getRadicadoPorNombre()).isEqualTo("Correo (automático)");
            assertThat(t.getAccionante()).isEqualTo("María Fernanda Pérez Niño");
            assertThat(t.getPlazo()).isEqualTo(2);
            assertThat(t.getFechaLimite()).isEqualTo(TutelaService.limite(t.getFechaRecepcion(), 2, TipoTutela.DIAS_HABILES));
            assertThat(t.getNotas()).contains("expediente.zip");
        });
        var t = servicio.detalle(tutelas.findAll().get(0).getId(), "jefe@prueba.co", null);
        assertThat(t.adjuntos()).singleElement().satisfies(a -> assertThat(a.nombreOriginal()).isEqualTo("Auto admisorio.pdf"));
        assertThat(pqrsf.count()).isZero();
        assertThat(esperaPqrsf.count()).isZero();
        assertThat(enviados("jefe@prueba.co", t.consecutivo())).isEqualTo(1);
        assertThat(enviados(JUEZ, "")).isZero(); // al juzgado no se le contesta solo

        // Ni el aviso que llegó al mismo buzón ni otra revisión crean otra
        buzon.revisar();
        assertThat(tutelas.count()).isEqualTo(1);
        assertThat(esperaPqrsf.count()).isZero();

        // La misma notificación por segunda vez espera a que alguien la mire; el desacato del mismo proceso es otra
        llega(JUEZ, "Notificación tutela", COMPLETO.formatted("00101"), Map.of(), Map.of());
        assertThat(servicio.espera(false, null)).singleElement().satisfies(r -> assertThat(r.notas()).anyMatch(n -> n.contains(t.consecutivo())));
        llega(JUEZ, "Apertura incidente de desacato tutela", COMPLETO.formatted("00101"), Map.of(), Map.of());
        assertThat(servicio.listar(null, null, null, null, null, null, null, null, 0, 10, null).getTotalElements()).isEqualTo(2);
        assertThat(servicio.detalle(t.id(), "jefe@prueba.co", null).relacionadas()).hasSize(2);
    }

    @Test
    void laIncompletaYLaQueNoSeReconoceEsperanYLasDemasSonPqrsf() throws Exception {
        llega(JUEZ, "Vinculación tutela", "Se le vincula al trámite.", Map.of("Auto-Submitted", "auto-generated"), Map.of()); // también si es una cuenta automática
        llega(JUEZ, "Reunión", "Los esperamos el lunes.", Map.of(), Map.of());
        assertThat(servicio.espera(false, null)).hasSize(2).anySatisfy(t -> {
            assertThat(t.tipo()).isEqualTo("Vinculación");
            assertThat(t.faltantes()).containsExactly("Número del proceso", "Accionante");
            assertThat(t.consecutivo()).isNull();
        }).anySatisfy(t -> assertThat(t.tipo()).isNull());
        assertThat(enviados("jefe@prueba.co", "por revisar en la sala de espera", 2)).isEqualTo(2);

        llega(JUEZ, "Respuesta automática: su mensaje", "Fue recibido. Tutela.", Map.of("Auto-Submitted", "auto-replied"), Map.of());
        llega("marta@prueba.co", "Queja", "Tengo una queja y pondré una tutela", Map.of(), Map.of());
        assertThat(tutelas.count()).isEqualTo(2);
        assertThat(esperaPqrsf.count()).isEqualTo(1);
    }

    @Test
    void laTutelaSeReconoceAunqueNoLaEnvieElJuzgado() throws Exception {
        // Sin los datos completos espera, igual que una PQRSF
        llega("marta@prueba.co", "Para jurídica", "Nos llegó una tutela del señor Pedro Gómez, por favor revisar.", Map.of(), Map.of());
        assertThat(servicio.espera(false, null)).singleElement().satisfies(t -> {
            assertThat(t.tipo()).isEqualTo("Acción de tutela");
            assertThat(t.consecutivo()).isNull();
            assertThat(t.notas().get(0)).contains("no la envía el juzgado", "marta@prueba.co");
        });
        // Con todos, se radica
        llega("marta@prueba.co", "Tutela Ana Ruiz", "El Juzgado Quinto Civil Municipal de Cúcuta admitió la tutela.\nRadicado: 2026-00345\nAccionante: Ana Ruiz Mora\nTérmino: dos (2) días", Map.of(), Map.of());
        assertThat(tutelas.findAll()).filteredOn(Tutela::radicada).singleElement().satisfies(t -> {
            assertThat(t.getAccionante()).isEqualTo("Ana Ruiz Mora");
            assertThat(t.getRadicadoExterno()).isEqualTo("2026-00345");
            assertThat(t.getPlazo()).isEqualTo(2);
        });
        assertThat(esperaPqrsf.count()).isZero();

        // Quien solo amenaza con ponerla tiene una PQRSF, y no de tipo tutela
        llega("marta@prueba.co", "Hola", "No me han entregado los medicamentos. Si no responden voy a poner una tutela.", Map.of(), Map.of());
        llega("marta@prueba.co", "Hola", "Voy a poner una tutela.", Map.of(), Map.of());
        assertThat(tutelas.count()).isEqualTo(2);
        assertThat(pqrsfPorCorreo.listar(false)).hasSize(2).extracting(s -> s.datos().get("tipoPeticion")).containsExactly("(R) Reclamo", "(P) Petición");
    }

    @Test
    void loDeUnEnteDeControlEsUnaPqrsf() throws Exception {
        String supersalud = "correointernosns@supersalud.gov.co";
        llega(supersalud, "Traslado de solicitud", "Radicado: 20269300401234\nPaciente: Ana Gómez\nCC 43111222\nDar respuesta en el término de tres (3) días hábiles.", Map.of(), Map.of());
        assertThat(tutelas.count()).isZero();
        var c = pqrsfPorCorreo.listar(false).get(0);
        assertThat(c.enteControl()).isEqualTo("Superintendencia Nacional de Salud");
        assertThat(c.notas()).anyMatch(n -> n.contains("20269300401234")).anyMatch(n -> n.contains("3 días hábiles"));
        assertThat(c.datos()).containsEntry("respCorreo", supersalud);
        assertThat(pqrsfPorCorreo.releer(c.id()).enteControl()).isEqualTo("Superintendencia Nacional de Salud");
        var p = pqrsfPorCorreo.aceptar(c.id(), "jefe@prueba.co", null, null);
        try {
            assertThat(p.getConsecutivo()).startsWith("PQRSF-CH-");
            assertThat(p.getOrigen()).isEqualTo("CORREO");
            assertThat(p.getEnteControl()).isEqualTo("Superintendencia Nacional de Salud");
            assertThat(p.getRespCorreo()).isEqualTo(supersalud);
            // Los correos van dirigidos al ente, no al paciente
            String senores = "Señores<br/><b>Superintendencia Nacional de Salud</b>";
            assertThat(co.clinicalhouse.pqrsf.mail.EmailTemplates.radicadoPorCorreo(p, java.util.List.of(), "")).contains(senores).doesNotContain("Apreciado");
            assertThat(co.clinicalhouse.pqrsf.mail.EmailTemplates.cambioEstado(pqrsf.findAll().get(0), "radicado", "revisado", null, "")).contains(senores).doesNotContain("Apreciado");

            // Un recordatorio de la misma no se descarta: lo mira una persona
            llega(supersalud, "Recordatorio " + p.getConsecutivo(), "Reiteramos el requerimiento.", Map.of(), Map.of());
            assertThat(pqrsfPorCorreo.listar(false)).singleElement().satisfies(r -> assertThat(r.notas().get(0)).contains("ya se recibió"));

            // Lo reenvía alguien de la IPS: igual es del ente, y a él se le responde
            llega("marta@prueba.co", "Fwd: Requerimiento", "De: Personería Municipal <quejas@personeriacucuta.gov.co>\nSolicitamos información del paciente.", Map.of(), Map.of());
            // Otra entidad pública que no se reconoce: no se pierde
            llega("salud@alcaldia-prueba.gov.co", "Invitación", "Los esperamos el lunes.", Map.of(), Map.of());
            assertThat(pqrsfPorCorreo.listar(false)).hasSize(3)
                    .anySatisfy(r -> { assertThat(r.enteControl()).startsWith("Personería"); assertThat(r.datos()).containsEntry("respCorreo", "quejas@personeriacucuta.gov.co"); })
                    .anySatisfy(r -> { assertThat(r.enteControl()).isNull(); assertThat(r.motivo()).contains("entidad pública"); });
            assertThat(tutelas.count()).isZero();
        } finally {
            pqrsf.deleteAll();
        }
    }

    private String ente(String[] v) throws Exception {
        return pqrsfPorCorreo.interpretar(null, "De: " + v[0] + " <marta@prueba.co>\nAsunto: " + v[1] + "\n\n" + v[2]).enteControl();
    }

    @Test
    void elEnteSeReconoceAunqueEscribaDesdeGmailYSePuedeMarcarAMano() throws Exception {
        String sns = "Superintendencia Nacional de Salud";
        for (String[] v : new String[][]{
                {"Marta", "Hola", "Soy de la Supersalud y tengo una queja", sns},
                {"Marta", "Traslado Supersalud", "Tengo una queja de un usuario", sns},
                {"Marta", "Queja", "La Superintendencia Nacional de Salud da traslado de la queja de un usuario.", sns},
                {"Marta", "Queja", "Tengo la queja de un usuario\n\nAtentamente,\nPersonería Municipal de Cúcuta", "Personería"},
                {"Personería de Cúcuta", "Queja", "Remitimos una queja", "Personería de Cúcuta"},
                {"Marta", "Queja", "Hola, somos un ente de control y tenemos una queja", "Ente de control"}})
            assertThat(ente(v)).as(v[1] + ": " + v[2]).isEqualTo(v[3]);
        // Un ciudadano que solo lo menciona sigue siendo un ciudadano
        for (String[] v : new String[][]{
                {"Marta", "Queja", "Si no responden pondré una queja ante la Supersalud"},
                {"Marta", "Queja con copia a la Supersalud", "Tengo una queja"},
                {"Marta", "Queja", "La Supersalud me informa que ustedes deben responder"},
                {"Marta", "Queja", "Señores\nPersonería Municipal\n\nTengo una queja"},
                {"Marta", "Queja", "Voy a acudir a los entes de control y a la Personería"},
                {"Marta", "Petición", "Requerimiento de información sobre mi cita"}})
            assertThat(ente(v)).as(v[1] + ": " + v[2]).isNull();

        try {
            llega("marta@prueba.co", "Hola", "Soy de la Supersalud y tengo una queja", Map.of(), Map.of());
            var c = pqrsfPorCorreo.listar(false).get(0);
            assertThat(c.enteControl()).isEqualTo(sns);
            assertThat(c.notas()).anyMatch(n -> n.contains("no es oficial"));
            // Lo que escribe un funcionario manda, también al volver a leer el correo
            assertThat(pqrsfPorCorreo.corregir(c.id(), Map.of("enteControl", ""), "jefe@prueba.co", null, null).enteControl()).isNull();
            assertThat(pqrsfPorCorreo.releer(c.id()).enteControl()).isNull();
            assertThat(pqrsfPorCorreo.corregir(c.id(), Map.of("enteControl", "Procuraduría"), "jefe@prueba.co", null, null).datos()).doesNotContainKey("enteControl");
            var p = pqrsfPorCorreo.aceptar(c.id(), "jefe@prueba.co", null, null);
            assertThat(p.getEnteControl()).isEqualTo("Procuraduría");
            // Ya radicada también se corrige
            assertThat(pqrsfServicio.completarDatos(p.getId(), Map.of("enteControl", ""), "jefe@prueba.co", null, null).getEnteControl()).isNull();
            assertThat(pqrsfServicio.completarDatos(p.getId(), Map.of("enteControl", "Contraloría"), "jefe@prueba.co", null, null).getEnteControl()).isEqualTo("Contraloría");
        } finally {
            pqrsf.deleteAll();
        }
    }

    @Test
    void laBandejaEmpiezaPorLaQueVenceAntesYSeFiltraPorPlazo() throws Exception {
        for (String n : List.of("00401", "00402", "00403", "00404")) llega(JUEZ, "Notificación tutela", COMPLETO.formatted(n), Map.of(), Map.of());
        LocalDateTime ahora = LocalDateTime.now().withNano(0);
        LocalDateTime[] limites = {ahora.plusDays(5), ahora.minusHours(2), ahora.minusDays(3), ahora.plusDays(2)};
        List<Tutela> todas = tutelas.findAll().stream().sorted(java.util.Comparator.comparing(Tutela::getConsecutivo)).toList();
        assertThat(todas).hasSize(4);
        for (int i = 0; i < 4; i++) {
            todas.get(i).setFechaRecepcion(ahora.minusDays(6));
            todas.get(i).setFechaLimite(limites[i]);
            if (i == 2) todas.get(i).setEstado(Tutela.SOLUCIONADO);
        }
        tutelas.saveAll(todas);
        String[] c = todas.stream().map(Tutela::getConsecutivo).toArray(String[]::new);
        java.util.function.Function<String, List<String>> ver = plazo -> servicio.bandeja(null, null, null, null, null, null, plazo, 0, 10, null)
                .map(t -> t.consecutivo()).getContent();
        assertThat(ver.apply(null)).containsExactly(c[1], c[3], c[0], c[2]); // la solucionada va al final
        assertThat(ver.apply("vencidas")).containsExactly(c[1]);
        assertThat(ver.apply("despues")).containsExactly(c[3], c[0]);
        assertThat(ver.apply("hoy")).isEmpty();
        // Con más de una página también se cuentan bien
        var pagina = servicio.bandeja(null, null, null, null, null, null, "todos", 1, 3, null);
        assertThat(pagina.getTotalElements()).isEqualTo(4);
        assertThat(pagina.getContent()).singleElement().satisfies(t -> assertThat(t.consecutivo()).isEqualTo(c[2]));
        assertThatThrownBy(() -> ver.apply("otro")).hasMessageContaining("Plazo no válido");
    }

    @Test
    void deLaSalaDeEsperaSeCompletaSeAceptaOSeCancela() throws Exception {
        llega(JUEZ, "Vinculación tutela", "Se le vincula al trámite.", Map.of(), Map.of());
        Long id = tutelas.findAll().get(0).getId();
        assertThatThrownBy(() -> servicio.aceptar(id, null, "jefe@prueba.co", null, null)).hasMessageContaining("Número del proceso");
        assertThatThrownBy(() -> servicio.cancelar(id, " ", "jefe@prueba.co", null, null)).hasMessageContaining("por qué");
        servicio.cancelar(id, "No es para la IPS", "jefe@prueba.co", null, null);
        assertThat(servicio.enEspera(null)).isZero();
        assertThat(servicio.espera(true, null)).hasSize(1);
        assertThatThrownBy(() -> servicio.aceptar(id, null, "jefe@prueba.co", null, null)).hasMessageContaining("ya la resolvió");
        servicio.devolver(id, "jefe@prueba.co", null, null);

        servicio.editar(id, datos("54001 41 05 002 2026 00777 00", "norte"), "jefe@prueba.co", null, null);
        var t = servicio.aceptar(id, null, "jefe@prueba.co", null, null);
        assertThat(t.consecutivo()).startsWith("TUT-CH-");
        assertThat(t.radicadoExterno()).isEqualTo("54001410500220260077700");
        assertThat(t.sede()).isEqualTo("Norte");
        // Se encuentra con guiones, aunque se guardó sin ellos
        assertThat(servicio.listar(null, "TUTELA", null, null, "Norte", "2026-00777", null, null, 0, 10, null).getTotalElements()).isEqualTo(1);
        assertThat(servicio.listar(null, "ENTE_CONTROL", null, null, null, null, null, null, 0, 10, null).getTotalElements()).isZero();
        // Ya radicada no puede quedar sin sus datos
        assertThatThrownBy(() -> servicio.editar(id, datos(" ", null), "jefe@prueba.co", null, null)).hasMessageContaining("no puede quedar sin");
    }

    @Test
    void elCorreoPegadoSeInterpretaYSeRadicaConLosDatosRevisados() throws Exception {
        String pegado = "De: Juzgado 02 Civil <" + JUEZ + ">\nAsunto: Notificación tutela\n\n" + COMPLETO.formatted("00202");
        var v = correos.interpretar(null, pegado);
        assertThat(v.faltantes()).isEmpty();
        assertThat(v.datos().accionante()).isEqualTo("María Fernanda Pérez Niño");
        assertThat(tutelas.count()).isZero();
        // Lo de un ente de control es una PQRSF: aquí solo se avisa
        var deEnte = correos.interpretar(null, "De: Personería Municipal <notificaciones@personeriacucuta.gov.co>\nAsunto: Requerimiento\n\nSolicitamos información.");
        assertThat(deEnte.datos().tipoId()).isNull();
        assertThat(deEnte.notas().get(0)).contains("ente de control", "Gestión de PQRSF");

        var t = correos.importar(null, pegado, v.datos(), false, null, "jefe@prueba.co", null, null);
        assertThat(t.consecutivo()).isNotNull();
        assertThat(t.origen()).isEqualTo("CORREO");
        assertThatThrownBy(() -> correos.importar(null, pegado, v.datos(), false, null, "jefe@prueba.co", null, null)).hasMessageContaining(t.consecutivo());
        // Los documentos de identidad llevan solo números
        var d = v.datos();
        var conLetras = new co.clinicalhouse.pqrsf.dto.TutelaDatosDTO(d.tipoId(), d.radicadoExterno(), d.entidad(), d.correoEntidad(), d.accionante(), "CC 1090-456",
                null, null, null, d.asunto(), null, null, d.fechaRecepcion(), d.plazo(), d.unidad(), null, null, null);
        assertThatThrownBy(() -> correos.importar(null, pegado + " con letras", conLetras, false, null, "jefe@prueba.co", null, null)).hasMessageContaining("solo números");
        assertThat(correos.importar(null, pegado + " otra", v.datos(), true, null, "jefe@prueba.co", null, null).estado()).isEqualTo("en espera");
    }

    @Test
    void elTerminoYLaFechaLimite() {
        LocalDateTime viernes = LocalDateTime.of(2026, 8, 14, 16, 0); // el lunes 17 es festivo
        assertThat(TutelaService.limite(viernes, 1, TipoTutela.DIAS_HABILES)).isEqualTo(LocalDateTime.of(2026, 8, 18, 18, 0));
        assertThat(TutelaService.limite(viernes, 48, TipoTutela.HORAS)).isEqualTo(LocalDateTime.of(2026, 8, 16, 16, 0));

        var t = radicar("1", null);
        assertThat(t.fechaLimite()).isEqualTo(t.fechaRecepcion().plusHours(24));
        assertThat(t.nivelSemaforo()).isEqualTo("VERDE");
        LocalDateTime exacta = LocalDateTime.now().plusDays(3).withNano(0);
        var e = servicio.editar(t.id(), new TutelaDatosDTO(t.tipoId(), "1", "Juzgado", null, "Ana Ruiz", null, null, null, null, null, null, null,
                t.fechaRecepcion(), null, null, exacta, null, null), "jefe@prueba.co", null, null);
        assertThat(e.fechaLimite()).isEqualTo(exacta);
        assertThat(e.limiteExacto()).isTrue();
        assertThatThrownBy(() -> servicio.crear(new TutelaDatosDTO(null, null, null, null, null, null, null, null, null, null, null, null,
                LocalDateTime.now().plusDays(1), null, null, null, null, null), null, null, false, null, "x", null, null)).hasMessageContaining("futura");
    }

    @Test
    void respondeAlJuzgadoConSuConsecutivo() throws Exception {
        var t = radicar("54001410500220260030300", "Norte");
        assertThatThrownBy(() -> servicio.cambiarEstado(t.id(), "solucionado", " ", "jefe@prueba.co", null, null)).hasMessageContaining("cómo se respondió");
        assertThatThrownBy(() -> servicio.solucionar(t.id(), "malo", "Respuesta al juzgado", null, "jefe@prueba.co", null, null)).hasMessageContaining("correo");
        servicio.cambiarEstado(t.id(), "en proceso", null, "jefe@prueba.co", null, null);
        var s = servicio.solucionar(t.id(), null, "Rendimos el informe solicitado.", List.of(new MockMultipartFile("archivos", "informe.pdf", "application/pdf", new byte[]{1, 2})),
                "jefe@prueba.co", null, null);
        assertThat(s.estado()).isEqualTo("solucionado");
        assertThat(s.consecutivoRespuesta()).startsWith("CH-20");
        assertThat(enviados(JUEZ, t.consecutivo())).isEqualTo(1);
        var solucion = soluciones.deTutela(t.id(), true);
        assertThat(solucion.respuestas()).singleElement().satisfies(r -> {
            assertThat(r.correoDestino()).isEqualTo(JUEZ);
            assertThat(r.mensaje()).isEqualTo("Rendimos el informe solicitado.");
            assertThat(r.archivos()).hasSize(1);
        });
        assertThatThrownBy(() -> servicio.cambiarEstado(t.id(), "radicado", null, "jefe@prueba.co", null, null)).hasMessageContaining("ya está solucionada");
        assertThatThrownBy(() -> servicio.editar(t.id(), datos("1", null), "jefe@prueba.co", null, null)).hasMessageContaining("solucionada");

        // Por la plataforma del juzgado, sin correo
        var otra = radicar("2", null);
        assertThat(servicio.cambiarEstado(otra.id(), "solucionado", "Se cargó en la plataforma", "jefe@prueba.co", null, null).consecutivoRespuesta()).isNotNull();
        assertThat(servicio.estadisticas(null)).containsEntry("total", 2L).containsEntry("pendientes", 0L);
    }

    @Test
    void elConsecutivoLlevaElAnioAlFinalYNoSeRepite() throws Exception {
        var hilos = Executors.newFixedThreadPool(6);
        try {
            List<Callable<String>> tareas = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                int n = i;
                tareas.add(() -> radicar("P" + n, null).consecutivo());
            }
            List<String> numeros = new ArrayList<>();
            for (var r : hilos.invokeAll(tareas)) numeros.add(r.get());
            assertThat(numeros).containsExactlyInAnyOrderElementsOf(java.util.stream.IntStream.rangeClosed(1, 12).mapToObj(n -> String.format("TUT-CH-%05d-%s", n, AA)).toList());
        } finally {
            hilos.shutdown();
        }
        // Las de otros años y las de otra numeración que empieza igual no cuentan; el número se compara como número
        var porNumero = tutelas.findAll().stream().sorted(java.util.Comparator.comparing(Tutela::getConsecutivo)).toList();
        Tutela otra = porNumero.get(0);
        otra.setConsecutivo("TUT-CH-99999-" + String.format("%02d", (Integer.parseInt(AA) + 1) % 100));
        tutelas.save(otra);
        Tutela norte = porNumero.get(1);
        norte.setConsecutivo("TUT-CH-NORTE-88888-" + AA);
        tutelas.save(norte);
        assertThat(consecutivos.listar()).filteredOn(s -> s.modulo().equals("Tutelas")).singleElement().satisfies(s -> {
            assertThat(s.siguiente()).isEqualTo("TUT-CH-00013-" + AA);
            assertThat(s.ultimo()).isEqualTo("TUT-CH-00012-" + AA);
            assertThat(s.numero()).isEqualTo(13);
            assertThat(s.anioAlFinal()).isTrue();
        });
    }

    @Test
    void avisaAntesDeVencerUnaSolaVez() throws Exception {
        if (usuarios.findByCorreo("ana@prueba.co").isEmpty()) usuarios.save(new Usuario("Ana Encargada", "ana@prueba.co", "x", "JEFE_SIAU", "Abogada"));
        var t = radicar("3", null);
        servicio.asignarResponsable(t.id(), "Ana Encargada", "jefe@prueba.co", null, null);
        assertThat(enviados("ana@prueba.co", "Le asignaron la " + t.consecutivo())).isEqualTo(1);
        ReflectionTestUtils.setField(alertas, "habilitadas", true);
        try {
            alertas.revisar();
            assertThat(tutelas.findById(t.id()).orElseThrow().getAvisoEnviado()).isNull();
            bd.update("update tutelas set fecha_recepcion = ?1, fecha_limite = ?2 where id = ?3", LocalDateTime.now().minusHours(25), LocalDateTime.now().minusHours(1), t.id());
            alertas.revisar();
            alertas.revisar();
            for (String a : List.of("ana@prueba.co", "jefe@prueba.co")) assertThat(enviados(a, t.consecutivo() + " se venció")).isEqualTo(1);
        } finally {
            ReflectionTestUtils.setField(alertas, "habilitadas", false);
        }
        assertThat(notificaciones.listar("ana@prueba.co", p -> null)).extracting("tipo").contains("NUEVA_TUTELA", "TUTELA_ASIGNADA", "TUTELA_VENCIDA");
    }

    @Test
    void elCatalogoSeAdministraYLoUsaElBuzon() throws Exception {
        assertThatThrownBy(() -> catalogo.guardar(null, "Acción de tutela", "TUTELA", null, "x y z", 1L, "HORAS", null, "a", null)).hasMessageContaining("Ya existe");
        assertThatThrownBy(() -> catalogo.guardar(null, "Nuevo", "TUTELA", null, "", 0L, "HORAS", null, "a", null)).hasMessageContaining("término");
        assertThatThrownBy(() -> catalogo.guardar(null, "Nuevo", "OTRA", null, "", 1L, "HORAS", null, "a", null)).hasMessageContaining("tutela o de un ente");
        var nuevo = catalogo.guardar(null, "Nulidad", "TUTELA", null, "nulidad;  decreta nulidad", 5L, "HORAS", 5L, "a", null);
        assertThat(nuevo.getPalabras()).isEqualTo("nulidad, decreta nulidad");
        try {
            llega(JUEZ, "Decreta nulidad tutela", COMPLETO.formatted("00404"), Map.of(), Map.of());
            assertThat(tutelas.findAll()).singleElement().satisfies(t -> assertThat(t.getTipo().getNombre()).isEqualTo("Nulidad"));
            assertThatThrownBy(() -> catalogo.eliminar(nuevo.getId(), "a", null)).hasMessageContaining("Desactívelo");
            catalogo.cambiarEstado(nuevo.getId(), false, "a", null);
            llega(JUEZ, "Decreta nulidad tutela", COMPLETO.formatted("00405"), Map.of(), Map.of());
            assertThat(tutelas.findAll()).extracting(t -> t.getTipo().getNombre()).contains("Acción de tutela");
        } finally {
            tutelas.deleteAll();
            catalogo.eliminar(nuevo.getId(), "a", null);
        }
    }

    private MockHttpServletResponse pedir(MockHttpServletRequestBuilder ruta, String correo) throws Exception {
        Usuario u = usuarios.findByCorreo(correo).orElseThrow();
        return mvc.perform(ruta.header("Authorization", "Bearer " + tokens.generarToken(correo, u.getRol(), u.getId()))).andReturn().getResponse();
    }

    @Test
    void cadaUnoVeSoloLoSuyo() throws Exception {
        assertThat(permisos.permisosDe("JEFE_SIAU")).contains(Permiso.LISTAR_TUTELAS, Permiso.ACEPTAR_TUTELAS).doesNotContain(Permiso.VER_TIPOS_TUTELA);
        assertThat(permisos.permisosDe("FUNCIONARIO_SIAU")).doesNotContain(Permiso.LISTAR_TUTELAS);
        if (usuarios.findByCorreo("fun@prueba.co").isEmpty()) usuarios.save(new Usuario("Fun", "fun@prueba.co", "x", "FUNCIONARIO_SIAU", "Auxiliar"));
        if (usuarios.findByCorreo("norte@prueba.co").isEmpty()) {
            // Los mismos permisos del Jefe SIAU, pero solo en sus sedes
            var rol = permisos.guardarRol(null, "Tutelas Norte", null, true, null, "a", null);
            permisos.guardar(rol.getCodigo(), java.util.Arrays.stream(Permiso.values()).filter(p -> p.getGrupo().equals("Tutelas")).map(Permiso::name).toList());
            Usuario u = new Usuario("Norte", "norte@prueba.co", "x", rol.getCodigo(), "Abogado");
            u.setSedes(new ArrayList<>(List.of("Norte")));
            usuarios.save(u);
        }
        var norte = radicar("4", "Norte");
        var sur = servicio.crear(datos("5", "Sur"), List.of(new MockMultipartFile("archivos", "auto.pdf", "application/pdf", new byte[]{1})), null, true, null, "jefe@prueba.co", null, null);

        assertThat(pedir(get("/api/tutelas"), "fun@prueba.co").getStatus()).isEqualTo(403);
        assertThat(pedir(get("/api/config/tipos_tutela"), "norte@prueba.co").getStatus()).isEqualTo(403);
        assertThat(pedir(get("/api/config/tipos_tutela"), "admin@clinicalhouse.co").getStatus()).isEqualTo(200);
        var lista = pedir(get("/api/tutelas"), "norte@prueba.co");
        lista.setCharacterEncoding("UTF-8");
        assertThat(lista.getContentAsString()).contains(norte.consecutivo()).doesNotContain(sur.consecutivo());
        assertThat(pedir(get("/api/tutelas/" + norte.id()), "norte@prueba.co").getStatus()).isEqualTo(200);
        assertThat(pedir(get("/api/tutelas/" + sur.id()), "norte@prueba.co").getStatus()).isEqualTo(403);
        assertThat(pedir(put("/api/tutelas/" + sur.id() + "/estado").contentType("application/json").content("{\"estado\":\"revisado\"}"), "norte@prueba.co").getStatus()).isEqualTo(403);
        String archivo = "/api/files/" + sur.adjuntos().get(0).nombreAlmacenado();
        assertThat(pedir(get(archivo), "norte@prueba.co").getStatus()).isEqualTo(403);
        assertThat(pedir(get(archivo), "admin@clinicalhouse.co").getStatus()).isEqualTo(200);

        // Crear por la API: incompleta queda en espera; con una sede ajena no se deja
        var creada = pedir(multipart("/api/tutelas").param("datos", "{\"tipoId\":" + tipo("Contraloría") + ",\"fechaRecepcion\":\"" + LocalDateTime.now().minusHours(1).withNano(0) + "\"}"), "norte@prueba.co");
        assertThat(creada.getStatus()).isEqualTo(201);
        assertThat(creada.getContentAsString(StandardCharsets.UTF_8)).contains("\"en espera\"", "Ente de control");
        assertThat(pedir(multipart("/api/tutelas").param("datos", "{\"sede\":\"Sur\"}"), "norte@prueba.co").getStatus()).isEqualTo(403);
        assertThat(pedir(multipart("/api/tutelas").param("datos", "{malo"), "norte@prueba.co").getStatus()).isEqualTo(400);
        assertThat(pedir(get("/api/tutelas/espera/pendientes"), "norte@prueba.co").getContentAsString()).isEqualTo("{\"pendientes\":1}");
    }

    @Test
    void enUnaBaseExistenteElModuloLeLlegaAlJefeConSuMismoAlcance() {
        permisosRol.deleteAll(permisosRol.findByRol("JEFE_SIAU").stream().filter(p -> p.getPermiso().contains("_TUTELAS")).toList());
        assertThat(permisosRol.findByRol("JEFE_SIAU")).extracting("permiso").contains("LISTAR_PQRSF:TODAS");
        permisos.otorgarGrupo("JEFE_SIAU", "Tutelas");
        permisos.otorgarGrupo("JEFE_SIAU", "Tutelas");
        assertThat(permisos.enTodasLasSedes("JEFE_SIAU", Permiso.LISTAR_TUTELAS)).isTrue();
        assertThat(permisos.permisosDe("JEFE_SIAU")).contains(Permiso.LISTAR_TUTELAS);
    }
}
