package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.repository.CorreoRevisadoRepository;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.SolicitudCorreoRepository;
import co.clinicalhouse.pqrsf.service.PqrsfService;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetup;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.mail.Flags;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Recorrido completo con un servidor de correo y una base de datos de mentira: nada sale a internet ni toca los datos reales. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:correo;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas",
        "logging.file.name=target/pruebas.log", "app.storage.upload-dir=target/adjuntos-prueba", "app.alertas.habilitadas=false",
        "spring.mail.host=127.0.0.1", "spring.mail.username=sistema@prueba.co", "spring.mail.password=clave",
        "spring.mail.properties.mail.smtp.starttls.enable=false", "spring.mail.properties.mail.smtp.starttls.required=false",
        "app.mail.enabled=true", "app.mail.from=sistema@prueba.co", "app.mail.siau-chief-email=jefe@prueba.co",
        "app.correo-entrante.habilitado=true", "app.correo-entrante.protocolo=imap", "app.correo-entrante.host=127.0.0.1",
        "app.correo-entrante.usuario=jefe@prueba.co", "app.correo-entrante.clave=cla ve", "app.correo-entrante.remitentes=marta@prueba.co, @eps.co",
        "app.correo-entrante.palabras=queja,reclamo,petición,pqrs", "app.correo-entrante.espera-inicial-segundos=86400"})
@Timeout(60)
class RadicacionPorCorreoTest {

    @RegisterExtension
    static final GreenMailExtension CORREO = new GreenMailExtension(new ServerSetup[]{ServerSetupTest.SMTP, ServerSetupTest.IMAP})
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("jefe@prueba.co", "clave").withUser("sistema@prueba.co", "clave")
                    .withUser("marta@prueba.co", "clave")).withPerMethodLifecycle(false);

    @DynamicPropertySource
    static void puertos(DynamicPropertyRegistry r) {
        r.add("spring.mail.port", ServerSetupTest.SMTP::getPort);
        r.add("app.correo-entrante.puerto", ServerSetupTest.IMAP::getPort);
    }

    @Autowired BuzonCorreoService buzon;
    @Autowired PqrsfRepository pqrsf;
    @Autowired CorreoRevisadoRepository revisados;
    @Autowired PqrsfService servicio;
    @Autowired RadicacionCorreoService correos;
    @Autowired SolicitudCorreoRepository espera;
    @Autowired co.clinicalhouse.pqrsf.service.ConsecutivoService numeracion;
    @Autowired co.clinicalhouse.pqrsf.repository.SerieConsecutivoRepository series;
    @Autowired org.springframework.transaction.PlatformTransactionManager transacciones;

    /** Revisa el buzón y la jefe acepta todo lo que quedó en espera. */
    private void revisarYAceptar() {
        buzon.revisar();
        correos.listar(false).forEach(c -> correos.aceptar(c.id(), "jefe@prueba.co", null, null));
    }

    @BeforeEach
    void alDia() {
        buzon.revisar();
        revisados.deleteAll();
        espera.deleteAll();
        pqrsf.deleteAll();
    }

    interface Ajuste { void en(MimeMessage m) throws Exception; }

    private void llega(String de, String asunto, String texto, Map<String, byte[]> anexos, Ajuste ajuste) throws Exception {
        MimeMessage m = new MimeMessage(CORREO.getSmtp().createSession());
        MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
        h.setFrom(new InternetAddress(de, "Marta Rojas Lima"));
        h.setTo("jefe@prueba.co");
        h.setSubject(asunto);
        h.setText(texto);
        for (var a : anexos.entrySet()) h.addAttachment(a.getKey(), new ByteArrayResource(a.getValue()));
        if (ajuste != null) ajuste.en(m);
        jakarta.mail.Transport.send(m);
    }

    /** Correos con ese asunto que el sistema le envió a esa cuenta (salen en segundo plano: hay que esperarlos). */
    private List<Message> delSistema(String cuenta, String asunto) throws Exception {
        for (int i = 0; ; i++) {
            List<Message> lista = Arrays.stream(CORREO.getReceivedMessagesForDomain(cuenta)).filter(m -> {
                try {
                    return m.getFrom()[0].toString().contains("sistema@prueba.co") && asunto.equals(m.getSubject());
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).map(m -> (Message) m).toList();
            if (!lista.isEmpty() || i > 50) return lista;
            Thread.sleep(100);
        }
    }

    @Test
    void radicaElFormatoYRespondeConElNumero() throws Exception {
        llega("marta@prueba.co", "Envío formato", "Buenas tardes, adjunto mi queja.", Map.of("formato.pdf", FormularioPqrsfTest.recurso("formato-queja.pdf")), null);
        buzon.revisar();
        buzon.revisar(); // no se radica dos veces
        // Venía completa: se radica sola, sin que nadie la acepte
        assertThat(pqrsf.count()).isEqualTo(1);
        Long id = espera.findAll().get(0).getId();
        assertThatThrownBy(() -> correos.aceptar(id, "otra@prueba.co", null, null)).hasMessageContaining("ya resolvió");
        assertThat(correos.pendientes()).isZero();

        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> {
            assertThat(p.getOrigen()).isEqualTo("CORREO");
            assertThat(p.getRadicadoPorNombre()).isEqualTo("Correo (automático)");
            assertThat(p.getPacPrimerNombre() + " " + p.getPacPrimerApellido()).isEqualTo("Pedro De La Cruz");
            assertThat(p.getPacNumeroDocumento()).isEqualTo("1020304050");
            assertThat(p.getPacEntidad()).isEqualTo("EPS Sura");
            assertThat(p.getTipoSolicitud()).isEqualTo("(Q) Queja");
            assertThat(p.getFamEmail()).isEqualTo("marta@prueba.co");
            assertThat(p.getObservaciones()).contains("Entidad avisada.", "adjunto mi queja");
            assertThat(p.getAceptaTratamientoDatos()).isNull();
        });
        String numero = pqrsf.findAll().get(0).getConsecutivo();
        List<Message> respuestas = delSistema("marta@prueba.co", "Re: Envío formato · Radicado " + numero);
        assertThat(respuestas).hasSize(1);
        Message r = respuestas.get(0);
        assertThat(r.getHeader("In-Reply-To")).hasSize(1);
        assertThat(com.icegreen.greenmail.util.GreenMailUtil.getWholeMessage(r)).contains(numero).doesNotContain("Datos que no");
        assertThat(espera.findAll()).singleElement().satisfies(c -> assertThat(c.getConsecutivo()).isEqualTo(numero));
        var detalle = servicio.obtenerPorId(pqrsf.findAll().get(0).getId(), "prueba", null);
        assertThat(detalle.getAdjuntos()).hasSize(1);
        assertThat(detalle.getTrazas().get(0).getObservacion()).contains("se radicó automáticamente", "Venían todos los datos");
    }

    @Test
    void avisaCuandoUnCorreoQuedaEnLaSalaDeEspera() throws Exception {
        String asunto = "[SIAU] Correo por revisar en la sala de espera: Queja aviso <b>";
        llega("marta@prueba.co", "Queja aviso <b>", "Tengo una queja por la demora en la cita.", Map.of(), null);
        buzon.revisar();
        assertThat(correos.pendientes()).isEqualTo(1);
        List<Message> avisos = delSistema("jefe@prueba.co", asunto);
        assertThat(avisos).hasSize(1);
        assertThat(avisos.get(0).getHeader("Auto-Submitted")).containsExactly("auto-generated");
        assertThat(co.clinicalhouse.pqrsf.mail.EmailTemplates.avisoSalaEspera(correos.listar(false).get(0), "https://siau.ejemplo.co"))
                .contains("marta@prueba.co", "Queja aviso &lt;b&gt;", "Datos que faltan", "Fecha límite", "https://siau.ejemplo.co/gestion").doesNotContain("aviso <b>");

        // El aviso llegó al mismo buzón: no se convierte en otra solicitud, y el correo no se avisa dos veces
        buzon.revisar();
        assertThat(correos.pendientes()).isEqualTo(1);
        assertThat(delSistema("jefe@prueba.co", asunto)).hasSize(1);

        // La que viene completa se radica sola: no hay nada que revisar
        llega("marta@prueba.co", "Formato completo", "Adjunto mi queja.", Map.of("formato.pdf", FormularioPqrsfTest.recurso("formato-queja.pdf")), null);
        buzon.revisar();
        assertThat(delSistema("marta@prueba.co", "Re: Formato completo · Radicado " + pqrsf.findAll().get(0).getConsecutivo())).hasSize(1);
        assertThat(Arrays.stream(CORREO.getReceivedMessagesForDomain("jefe@prueba.co")).filter(m -> {
            try {
                return m.getSubject().contains("sala de espera: Formato completo");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        })).isEmpty();
    }

    @Test
    void siVieneCompletaPeroNoSePuedeRadicarQuedaEnEspera() throws Exception {
        bd.execute("alter table pqrsf add constraint falla_prueba check (consecutivo is null)");
        try {
            llega("marta@prueba.co", "Envío formato", "Adjunto mi queja.", Map.of("formato.pdf", FormularioPqrsfTest.recurso("formato-queja.pdf")), null);
            buzon.revisar();
            assertThat(pqrsf.count()).isZero();
            assertThat(correos.listar(false)).singleElement().satisfies(c -> assertThat(c.faltantes()).isEmpty());
        } finally {
            bd.execute("alter table pqrsf drop constraint falla_prueba");
        }
        revisarYAceptar();
        assertThat(pqrsf.count()).isEqualTo(1);
    }

    @Test
    void elPlazoCorreDesdeQueLlegoElCorreo() throws Exception {
        var c = correos.importar(null, "De: Marta Rojas <marta@prueba.co>\nAsunto: Queja\n\nTengo una queja", "jefe@prueba.co", null, null);
        assertThat(c.tiempo().nivelRiesgo()).isEqualTo("PRIORIZADO");
        assertThat(c.tiempo().nivelSemaforo()).isEqualTo("VERDE");
        var haceTreintaHoras = java.time.LocalDateTime.now().minusHours(30).withNano(0);
        bd.update("update solicitudes_correo set recibido_el = ? where id = ?", haceTreintaHoras, c.id());

        // Una queja (24 horas) ya está vencida en la sala de espera; si es una petición (48 horas), todavía no
        assertThat(correos.listar(false).get(0).tiempo().nivelSemaforo()).isEqualTo("ROJO");
        assertThat(correos.corregir(c.id(), Map.of("tipoPeticion", "(P) Petición"), "jefe@prueba.co", null, null).tiempo().nivelSemaforo()).isEqualTo("AMARILLO");
        correos.corregir(c.id(), Map.of("tipoPeticion", "(Q) Queja"), "jefe@prueba.co", null, null);

        // Cancelada no tiene plazo; al devolverla, el tiempo no volvió a empezar
        CORREO.setUser("marta@prueba.co", "clave");
        correos.rechazar(c.id(), null, "Re: Queja", "No cumple con los requisitos", "jefe@prueba.co", null, null);
        assertThat(correos.listar(true).get(0).tiempo()).isNull();
        correos.devolver(c.id(), "jefe@prueba.co", null, null);

        var p = correos.aceptar(c.id(), "jefe@prueba.co", null, null);
        var guardada = servicio.obtenerPorId(p.getId(), "prueba", null);
        assertThat(guardada.getNivelSemaforo()).isEqualTo("ROJO");
        assertThat(guardada.getInicioPlazo()).isEqualTo(haceTreintaHoras);
        assertThat(guardada.getFechaLimite()).isEqualTo(haceTreintaHoras.plusHours(24));
        assertThat(guardada.getFechaRadicacion()).isAfter(haceTreintaHoras.plusHours(29)); // la de radicación sigue siendo la real
    }

    @Test
    void siSoloFaltaSaberElTipoEsperaAQueLoConfirmen() throws Exception {
        String texto = "Asunto: Documento\n\nEscribo por mi mamá.";
        Map<String, String> todo = new java.util.HashMap<>(Map.of("pacEntidad", "Sanitas", "pacRegimen", "Contributivo", "pacPoblacion", "Ninguno"));
        for (String q : List.of("fam", "pac")) todo.putAll(Map.of(q + "PrimerNombre", "Rosa", q + "PrimerApellido", "Lima", q + "TipoDocumento", "Cedula Ciudadanía",
                q + "NumeroDocumento", "43111222", q + "Direccion", "Calle 5 # 3-20", q + "Telefono", "+57 3109994455"));
        var c = correos.importar(null, texto, todo, "jefe@prueba.co", null, null);
        assertThat(c.faltantes()).singleElement().asString().startsWith("Tipo de solicitud");
        assertThat(c.estado()).isEqualTo("PENDIENTE");

        todo.put("tipoPeticion", "(Q) Queja");
        var lista = correos.importar(null, texto + " Gracias.", todo, "jefe@prueba.co", null, null);
        assertThat(lista.estado()).isEqualTo("ACEPTADA");
        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> {
            assertThat(p.getConsecutivo()).isEqualTo(lista.consecutivo());
            assertThat(p.getOrigen()).isEqualTo("CORREO");
            assertThat(p.getRadicadoPor()).isEqualTo("jefe@prueba.co");
        });
    }

    @Test
    void soloRadicaLosQueTienenVocabulario() throws Exception {
        llega("marta@prueba.co", "Reunión del martes", "Hola, ¿confirmamos la reunión?", Map.of("acta.docx", FormularioPqrsfTest.word(FormularioPqrsfTest.p("Acta"))), null);
        llega("extrano@otro.co", "Queja", "Tengo una queja", Map.of(), null);
        llega("marta@prueba.co", "Respuesta automática", "Recibí su queja", Map.of(), m -> m.setHeader("Auto-Submitted", "auto-replied"));
        llega("marta@prueba.co", "Re: Queja", "Listo, gracias.\n\nEl lun, 21 dic 2026 a las 8:00, Jefe <jefe@prueba.co> escribió:\n> su queja", Map.of(),
                m -> m.setHeader("In-Reply-To", "<otro@x>"));
        llega("marta@prueba.co", "Mi solicitud PQRSF-CH-2026-00001", "¿Cómo va mi queja?", Map.of(), null);
        buzon.revisar();

        assertThat(pqrsf.count()).isZero();
        assertThat(espera.count()).isZero();
        // Del remitente no autorizado no queda ningún registro
        assertThat(revisados.findAll()).hasSize(4).allSatisfy(c -> assertThat(c.getAsunto()).isNull());
        for (Message m : CORREO.getReceivedMessagesForDomain("jefe@prueba.co")) assertThat(m.isSet(Flags.Flag.SEEN)).isFalse();
    }

    @Test
    void siFaltanDatosRadicaYSePuedenCompletar() throws Exception {
        llega("alguien@eps.co", "Reclamo por medicamentos", "Nombre del paciente: Ana Gómez\nEPS: Sura\nNo le entregan la insulina.",
                Map.of("foto.zip", new byte[]{1}, "dañado.pdf", new byte[]{1, 2, 3}), null);
        revisarYAceptar();

        Pqrsf p = pqrsf.findAll().get(0);
        assertThat(p.getTipoSolicitud()).isEqualTo("(R) Reclamo");
        assertThat(p.getPacPrimerNombre()).isEqualTo("Ana");
        assertThat(p.getPacNumeroDocumento()).isEqualTo("No informado");
        assertThat(p.getDescripcion()).contains("insulina");
        String traza = servicio.obtenerPorId(p.getId(), "prueba", null).getTrazas().get(0).getObservacion();
        assertThat(traza).contains("Número de documento del paciente", "foto.zip", "dañado.pdf");

        var listo = servicio.completarDatos(p.getId(), Map.of("pacNumeroDocumento", "43111222", "pacTelefono", "+57 3001112233"), "jefe@prueba.co", null, null);
        assertThat(listo.getPacNumeroDocumento()).isEqualTo("43111222");
        assertThatThrownBy(() -> servicio.completarDatos(p.getId(), Map.of("pacTelefono", "123"), "jefe@prueba.co", null, null))
                .hasMessageContaining("Teléfono del paciente");
        assertThat(pqrsf.findById(p.getId()).orElseThrow().getPacTelefono()).isEqualTo("+57 3001112233");
    }

    @Test
    void seCompletaEnLaSalaDeEsperaYNoSePierdeAlVolverALeer() throws Exception {
        llega("marta@prueba.co", "Mi mamá", "Mi nombre es Marta Rojas. Escribo por mi mamá Rosa Lima Díaz. Llevamos tres semanas esperando la cita y nadie nos contesta.", Map.of(), null);
        buzon.revisar();
        var c = correos.listar(false).get(0);
        assertThat(c.faltantes()).contains("Dirección del paciente", "EPS o entidad", "Teléfono del paciente");

        // Un dato mal escrito no guarda nada
        assertThatThrownBy(() -> correos.corregir(c.id(), Map.of("pacEntidad", "Sanitas", "pacTelefono", "123"), "jefe@prueba.co", null, null)).hasMessageContaining("Teléfono del paciente");
        assertThat(correos.listar(false).get(0).datos()).isEqualTo(c.datos());

        var e = correos.corregir(c.id(), Map.of("pacEntidad", "Sanitas", "pacTelefono", "310 999 4455", "pacTipoDocumento", "Cedula Ciudadanía", "pacNumeroDocumento", "43.111.222",
                "pacPrimerNombre", "rosa", "tipoPeticion", "(Q) Queja", "pacDireccion", "No informado", "respCorreo", "Marta2@prueba.co", "comunicacion", "Llamada con la hija."), "jefe@prueba.co", null, null);
        assertThat(e.datos()).containsEntry("pacEntidad", "Sanitas").containsEntry("pacTelefono", "+57 3109994455").containsEntry("pacNumeroDocumento", "43111222")
                .containsEntry("pacPrimerNombre", "Rosa").containsEntry("tipoPeticion", "(Q) Queja");
        assertThat(e.faltantes()).contains("Dirección del paciente").doesNotContain("EPS o entidad", "Teléfono del paciente");
        assertThat(e.notas()).anyMatch(n -> n.contains("EPS o entidad") && n.contains("Llamada con la hija") && !n.contains("Primer nombre"));

        var r = correos.releer(c.id());
        assertThat(r.datos()).isEqualTo(e.datos());
        assertThat(r.faltantes()).isEqualTo(e.faltantes());
        assertThat(r.notas()).anyMatch(n -> n.contains("Llamada con la hija"));

        var p = correos.aceptar(c.id(), "jefe@prueba.co", null, null);
        assertThat(p.getPacEntidad()).isEqualTo("Sanitas");
        assertThat(p.getTipoSolicitud()).isEqualTo("(Q) Queja");
        assertThat(p.getRespCorreo()).isEqualTo("marta2@prueba.co");
        assertThat(servicio.obtenerPorId(p.getId(), "prueba", null).getTrazas()).anyMatch(t -> t.getObservacion().contains("Llamada con la hija"));
        assertThatThrownBy(() -> correos.corregir(c.id(), Map.of("pacEntidad", "Sura"), "jefe@prueba.co", null, null)).hasMessageContaining("ya resolvió");

        // Ya radicada: se completa lo que faltaba y queda cómo se supo; el tipo y la descripción no se tocan
        var listo = servicio.completarDatos(p.getId(), Map.of("pacDireccion", "Calle 5 # 3-20", "tipoPeticion", "(F) Felicitación", "comunicacion", "Visita a la sede"), "jefe@prueba.co", null, null);
        assertThat(listo.getPacDireccion()).isEqualTo("Calle 5 # 3-20");
        assertThat(listo.getTipoSolicitud()).isEqualTo("(Q) Queja");
        assertThat(listo.getTrazas()).anyMatch(t -> t.getObservacion().equals("Datos completados: Dirección del paciente. Comunicación con el paciente: Visita a la sede"));
    }

    @Test
    void seGeneraDesdeElTextoConLoCorregidoEnLaHoja() throws Exception {
        String texto = "De: Marta Rojas <marta@prueba.co>\nAsunto: Mi mamá\n\nMi mamá Rosa Lima Díaz lleva tres semanas esperando la cita y nadie nos contesta.";
        assertThatThrownBy(() -> correos.importar(null, texto, Map.of("respCelular", "123"), "jefe@prueba.co", null, null)).hasMessageContaining("Celular para la respuesta");
        assertThat(correos.pendientes()).isZero();

        var c = correos.importar(null, texto, Map.of("pacEntidad", "Sanitas", "medioRespuesta", "B", "respCelular", "3101112233", "respTelefono", "607 571 2345", "observaciones", "Urgente"),
                "jefe@prueba.co", null, null);
        assertThat(c.datos()).containsEntry("pacPrimerNombre", "Rosa").containsEntry("pacEntidad", "Sanitas").containsEntry("respTelefono", "6075712345");
        assertThat(c.faltantes()).doesNotContain("EPS o entidad");
        var p = correos.aceptar(c.id(), "jefe@prueba.co", null, null);
        assertThat(p.getMedioRespuesta()).isEqualTo("B");
        assertThat(p.getRespCelular()).isEqualTo("+57 3101112233");
        assertThat(p.getObservaciones()).isEqualTo("Urgente");
    }

    @Test
    void quienEscribeEsElPacienteSiNoMencionaAOtraPersona() throws Exception {
        llega("marta@prueba.co", "Queja", "Me atendieron mal", Map.of(), null);
        buzon.revisar();
        // Lo que se dedujo queda avisado para que la jefe lo confirme antes de aceptar
        assertThat(correos.listar(false).get(0).notas()).anyMatch(n -> n.contains("el paciente es quien escribe"));
        revisarYAceptar();
        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> {
            assertThat(p.getPacPrimerNombre()).isEqualTo("Marta");
            assertThat(p.getPacPrimerApellido()).isEqualTo("Rojas");
            assertThat(p.getPacNumeroDocumento()).isEqualTo("No informado");
        });
    }

    @Test
    void siHablaDeOtraPersonaSinNombrarlaQuedaNoInformado() throws Exception {
        llega("marta@prueba.co", "Queja", "A mi papá lo atendieron mal", Map.of(), null);
        revisarYAceptar();
        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> {
            assertThat(p.getPacPrimerNombre()).isEqualTo("No informado");
            assertThat(p.getFamPrimerNombre()).isEqualTo("Marta");
        });
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    void llenaLaPqrsfConUnaCartaEscaneada() throws Exception {
        byte[] carta = LectorImagenesTest.escaneado(LectorImagenesTest.hoja(-1, "Paciente: Luis Mora Ruiz", "Cédula de ciudadanía: 88.111.222",
                "Dirección: Calle 10 # 20-30 barrio Centro", "EPS: Sanitas", "Presento una queja porque la enfermera no volvió."));
        org.junit.jupiter.api.Assumptions.assumeFalse(LectorAnexos.leer("c.pdf", carta).isEmpty());
        llega("marta@prueba.co", "Documento", "Adjunto carta de mi esposo", Map.of("carta.pdf", carta), null);
        buzon.revisar();
        var c = correos.listar(false).get(0);
        assertThat(c.datos()).containsEntry("pacPrimerNombre", "Luis").containsEntry("pacNumeroDocumento", "88111222").containsEntry("pacEntidad", "Sanitas")
                .containsEntry("tipoPeticion", "(Q) Queja").containsEntry("famPrimerNombre", "Marta");
        assertThat(c.notas()).anyMatch(n -> n.contains("escaneado"));
    }

    @Test
    void elFormatoEnWordSeReconoceSinPalabrasEnElMensaje() throws Exception {
        llega("marta@prueba.co", "Documento", "Adjunto", Map.of("doc.docx", FormularioPqrsfTest.formatoWord()), null);
        revisarYAceptar();
        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> assertThat(p.getTipoSolicitud()).isEqualTo("(R) Reclamo"));
    }

    @Test
    void entiendeUnaQuejaSinPalabrasDelVocabularioYSePuedeRechazar() throws Exception {
        llega("marta@prueba.co", "Mi mamá", "Buenas, mi nombre es Marta Rojas. Llevamos tres semanas esperando la cita y nadie nos contesta. Mi cel 300 111 22 33",
                Map.of("carta.docx", FormularioPqrsfTest.word(FormularioPqrsfTest.p("La paciente Rosa Lima Díaz, C.C. 43111222, está afiliada a Nueva EPS."))), null);
        buzon.revisar();

        var c = correos.listar(false).get(0);
        assertThat(c.motivo()).contains("nadie nos contesta");
        assertThat(c.datos()).containsEntry("tipoPeticion", "(R) Reclamo").containsEntry("pacPrimerNombre", "Rosa")
                .containsEntry("pacNumeroDocumento", "43111222").containsEntry("famPrimerNombre", "Marta");
        assertThat(c.datos().get("pacEntidad")).isEqualToIgnoringCase("Nueva EPS");
        assertThat(c.datos().get("famTelefono")).contains("3001112233");
        assertThat(c.datos().get("descripcionPeticion")).contains("nadie nos contesta", "Rosa Lima");
        assertThat(c.adjuntos()).hasSize(1);
        assertThat(espera.tieneArchivo(c.adjuntos().get(0).nombreAlmacenado())).isTrue();

        assertThat(correos.releer(c.id()).datos()).isEqualTo(c.datos()); // leerlo otra vez da lo mismo
        assertThatThrownBy(() -> correos.rechazar(c.id(), null, " ", "No cumple con los requisitos", "jefe@prueba.co", null, null)).hasMessageContaining("asunto");
        assertThat(correos.pendientes()).isEqualTo(1);
        correos.rechazar(c.id(), "Es una prueba", "Re: cancelada por prueba", "Señora Marta:\n\nSu solicitud no cumple <con> los requisitos.", "jefe@prueba.co", null, null);
        Message aviso = delSistema("prueba.co", "Re: cancelada por prueba").get(0);
        assertThat(aviso.getAllRecipients()).singleElement().hasToString("marta@prueba.co");
        assertThat(aviso.getHeader("In-Reply-To")).isNotEmpty();
        assertThat(com.icegreen.greenmail.util.GreenMailUtil.getBody(aviso)).contains("requisitos");
        assertThat(correos.listar(true).get(0).correoCancelacion()).contains("Re: cancelada por prueba", "no cumple <con>");
        assertThat(correos.pendientes()).isZero();
        assertThat(correos.listar(true)).singleElement().satisfies(x -> assertThat(x.motivoRechazo()).isEqualTo("Es una prueba"));
        assertThatThrownBy(() -> correos.aceptar(c.id(), "jefe@prueba.co", null, null)).hasMessageContaining("ya resolvió");
        correos.devolver(c.id(), "jefe@prueba.co", null, null);
        assertThat(correos.pendientes()).isEqualTo(1);
        assertThat(pqrsf.count()).isZero();
    }

    // ------------------------------------------------------------ Correos exportados, respuestas con archivos y consecutivos

    @Autowired co.clinicalhouse.pqrsf.repository.EncuestaSatisfaccionRepository encuestas;
    @Autowired co.clinicalhouse.pqrsf.service.EncuestaService satisfaccion;
    @Autowired co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos;
    @Autowired org.springframework.transaction.support.TransactionTemplate transaccion;

    private static org.springframework.web.multipart.MultipartFile archivo(String nombre, byte[] contenido) {
        return new org.springframework.mock.web.MockMultipartFile("archivos", nombre, null, contenido);
    }

    @Test
    void seAgregaUnCorreoDescargadoDeGmailQueElSistemaHabiaDescartado() throws Exception {
        llega("marta@prueba.co", "Documento", "Hola, mi nombre es Marta Rojas, le envío lo de mi mamá Rosa Lima Díaz, C.C. 43111222.",
                Map.of("foto.pdf", FormularioPqrsfTest.recurso("formato-queja.pdf")), m -> m.setHeader("X-Prueba", "1"));
        Message ultimo = null; // los avisos del sistema salen en segundo plano y pueden llegar después
        for (Message m : CORREO.getReceivedMessages()) if (m.getHeader("X-Prueba") != null) ultimo = m;
        var bytes = new java.io.ByteArrayOutputStream();
        ultimo.writeTo(bytes);
        var eml = archivo("Documento.eml", bytes.toByteArray());

        var vista = correos.interpretar(List.of(eml), null);
        assertThat(vista.remitente()).isEqualTo("marta@prueba.co");
        assertThat(vista.datos()).containsEntry("pacPrimerNombre", "Pedro").containsEntry("pacNumeroDocumento", "1020304050");
        assertThat(vista.adjuntos()).singleElement().satisfies(a -> assertThat(a.nombreOriginal()).isEqualTo("foto.pdf"));
        assertThat(correos.pendientes()).isZero(); // ver cómo queda no guarda nada

        var c = correos.importar(List.of(eml), null, "jefe@prueba.co", null, null);
        assertThat(c.datos()).isEqualTo(vista.datos());
        assertThatThrownBy(() -> correos.importar(List.of(eml), null, "jefe@prueba.co", null, null)).hasMessageContaining(c.consecutivo());
        buzon.revisar(); // el mismo correo, leído del buzón, no entra otra vez
        assertThat(correos.pendientes()).isZero();
        assertThat(pqrsf.count()).isEqualTo(1);
        String numero = c.consecutivo(); // venía completo: se radicó al agregarlo
        assertThat(delSistema("marta@prueba.co", "Re: Documento · Radicado " + numero)).hasSize(1);
        assertThatThrownBy(() -> correos.importar(List.of(eml), null, "jefe@prueba.co", null, null)).hasMessageContaining(numero);
    }

    @Test
    void unTextoSinRemitenteSeRadicaSinResponderle() throws Exception {
        var c = correos.importar(null, "Asunto: Mi mamá\n\nLa paciente Rosa Lima Díaz, C.C. 43111222, de Nueva EPS, necesita su historia.", "jefe@prueba.co", null, null);
        assertThat(c.motivo()).startsWith("la agregó un funcionario");
        assertThat(c.asunto()).isEqualTo("Mi mamá");
        assertThat(correos.releer(c.id()).motivo()).startsWith("la agregó un funcionario");
        assertThat(correos.aceptar(c.id(), "jefe@prueba.co", null, null).getConsecutivo()).startsWith("PQRSF-CH-");
        assertThat(pqrsf.findAll()).singleElement().satisfies(p -> assertThat(p.getPacNumeroDocumento()).isEqualTo("43111222"));
        assertThatThrownBy(() -> correos.interpretar(List.of(), " ")).hasMessageContaining("pegue");
    }

    @Test
    void laRespuestaLlegaConSusArchivos() throws Exception {
        correos.aceptar(correos.importar(null, "De: Marta Rojas <marta@prueba.co>\nAsunto: Queja\n\nTengo una queja", "jefe@prueba.co", null, null).id(),
                "jefe@prueba.co", null, null);
        Long id = pqrsf.findAll().get(0).getId();
        var dto = new co.clinicalhouse.pqrsf.dto.RespuestaCorreoDTO();
        dto.setCorreoDestino("marta@prueba.co");
        dto.setAsunto("Respuesta con archivos");
        dto.setMensaje("Le enviamos la respuesta con sus soportes.");
        byte[] pdf = FormularioPqrsfTest.recurso("formato-queja.pdf");
        assertThatThrownBy(() -> servicio.responderPorCorreo(id, dto, List.of(archivo("virus.exe", pdf)), "jefe@prueba.co", null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> servicio.responderPorCorreo(id, dto, List.of(archivo("a.pdf", java.util.Arrays.copyOf(pdf, 16 * 1024 * 1024))), "jefe@prueba.co", null, null))
                .hasMessageContaining("15 MB");
        var p = servicio.responderPorCorreo(id, dto, List.of(archivo("Respuesta médica ñ.pdf", pdf), archivo("soporte.docx", FormularioPqrsfTest.formatoWord())), "jefe@prueba.co", null, null);
        assertThat(p.getAdjuntos()).hasSize(2).allMatch(a -> a.isEnRespuesta());
        assertThat(servicio.obtenerPorId(id, "prueba", null).getAdjuntos()).hasSize(2);

        Message m = delSistema("marta@prueba.co", "Respuesta con archivos").get(0);
        var recibido = CorreoEntrante.leer(m, "x");
        assertThat(recibido.anexos()).extracting(CorreoEntrante.Anexo::nombre).containsExactly("Respuesta médica ñ.pdf", "soporte.docx");
        assertThat(recibido.anexos().get(0).contenido()).isEqualTo(pdf);
    }

    @Test
    void variasRadicacionesALaVezNoRepitenNiSaltanNumeros() throws Exception {
        for (int i = 0; i < 12; i++) correos.importar(null, "Tengo una queja número " + i, "jefe@prueba.co", null, null);
        var hilos = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            var tareas = correos.listar(false).stream().<java.util.concurrent.Callable<String>>map(c -> () -> correos.aceptar(c.id(), "jefe@prueba.co", null, null).getConsecutivo()).toList();
            List<String> numeros = new java.util.ArrayList<>();
            for (var r : hilos.invokeAll(tareas)) numeros.add(r.get());
            int anio = java.time.Year.now(java.time.ZoneId.of("America/Bogota")).getValue();
            assertThat(numeros).containsExactlyInAnyOrderElementsOf(java.util.stream.IntStream.rangeClosed(1, 12).mapToObj(n -> String.format("PQRSF-CH-%d-%05d", anio, n)).toList());
        } finally {
            hilos.shutdownNow();
        }
    }

    @Autowired co.clinicalhouse.pqrsf.repository.UsuarioRepository usuarios;
    @Autowired co.clinicalhouse.pqrsf.service.AlertasSemaforoService alertas;
    @Autowired org.springframework.jdbc.core.JdbcTemplate bd;

    @Test
    void siElCorreoDeCancelacionNoSaleLaSolicitudSigueEnEspera() throws Exception {
        var c = correos.importar(null, "De: Marta Rojas <marta@prueba.co>\nAsunto: Queja\n\nTengo una queja", "jefe@prueba.co", null, null);
        CORREO.getSmtp().stopService();
        try {
            assertThatThrownBy(() -> correos.rechazar(c.id(), null, "Re: Queja", "No cumple con los requisitos", "jefe@prueba.co", null, null)).isInstanceOf(IllegalStateException.class);
        } finally {
            CORREO.reset();
            CORREO.setUser("jefe@prueba.co", "clave");
            CORREO.setUser("sistema@prueba.co", "clave");
            CORREO.setUser("marta@prueba.co", "clave");
        }
        assertThat(correos.pendientes()).isEqualTo(1);
        // Sin remitente no hay a quién escribirle, pero sí se puede cancelar
        var sin = correos.importar(null, "Tengo una queja de la cita", "jefe@prueba.co", null, null);
        assertThat(correos.rechazar(sin.id(), "No cumple", null, null, "jefe@prueba.co", null, null).correoCancelacion()).isNull();
    }

    @Test
    void avisaAlAsignarYCuandoSeVence() throws Exception {
        usuarios.save(new co.clinicalhouse.pqrsf.model.Usuario("Ana Encargada", "ana@funcionarios.co", "x", "FUNCIONARIO_SIAU", "Auxiliar"));
        var r = correos.aceptar(correos.importar(null, "Tengo una queja de la cita", "jefe@prueba.co", null, null).id(), "jefe@prueba.co", null, null);
        String asignada = "Le asignaron la " + r.getConsecutivo(), vencida = "La " + r.getConsecutivo() + " se venció y no tiene solución";
        servicio.asignarResponsable(r.getId(), "Ana Encargada", "", "jefe@prueba.co", null, null);
        servicio.asignarResponsable(r.getId(), "Ana Encargada", "", "jefe@prueba.co", null, null); // ya la tenía: no se repite
        servicio.asignarResponsable(r.getId(), "Sin asignar", "", "jefe@prueba.co", null, null);
        assertThat(delSistema("funcionarios.co", asignada)).hasSize(1);
        servicio.asignarResponsable(r.getId(), "Ana Encargada", "", "jefe@prueba.co", null, null);

        java.util.function.LongConsumer faltan = minutos -> {
            var p = pqrsf.findById(r.getId()).orElseThrow();
            p.fijarReglas(new co.clinicalhouse.pqrsf.sla.SlaPolicy.Reglas(72, 0.5, null));
            pqrsf.save(p);
            // La fecha de radicación no se puede cambiar desde el sistema: aquí se adelanta en la base de pruebas
            bd.update("update pqrsf set fecha_radicacion = ?1, inicio_plazo = ?1 where id = ?2", java.time.LocalDateTime.now().plusMinutes(minutos).minusHours(72), r.getId());
        };
        org.springframework.test.util.ReflectionTestUtils.setField(alertas, "habilitadas", true); // en las demás pruebas van apagadas
        try {
            faltan.accept(5 * 60);
            alertas.revisar(); // segundo aviso: a la encargada y al jefe SIAU, porque el área no tiene jefe
            assertThat(delSistema("funcionarios.co", "Faltan 5 horas para que venza la " + r.getConsecutivo())).hasSize(1);
            faltan.accept(-60);
            alertas.revisar();
            alertas.revisar(); // cada aviso sale una sola vez
            assertThat(delSistema("funcionarios.co", vencida)).hasSize(1);
            assertThat(delSistema("prueba.co", vencida)).hasSize(1);
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(alertas, "habilitadas", false);
        }
    }

    @Test
    void losConsecutivosSeGestionanDesdeConfiguracion() throws Exception {
        int anio = java.time.Year.now(java.time.ZoneId.of("America/Bogota")).getValue();
        String de = "De: Marta Rojas <marta@prueba.co>\nAsunto: Queja\n\nTengo una queja ";
        java.util.function.Function<String, String> radicar = t -> {
            try {
                return correos.aceptar(correos.importar(null, de + t, "jefe@prueba.co", null, null).id(), "jefe@prueba.co", null, null).getConsecutivo();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        };
        try {
            assertThat(radicar.apply("uno")).isEqualTo("PQRSF-CH-" + anio + "-00001");
            assertThat(numeracion.listar()).extracting("modulo").containsExactly("PQRSF", "Reintegros", "Tutelas", "Satisfacción", "Respuestas y solicitudes internas");
            assertThat(numeracion.listar().get(0).siguiente()).isEqualTo("PQRSF-CH-" + anio + "-00002");

            // El prefijo de otro módulo o un prefijo mal escrito no se aceptan
            assertThatThrownBy(() -> numeracion.guardar("PQRSF-CH", "CH-REI", "a", null)).hasMessageContaining("otro módulo");
            for (String malo : List.of("", "CH 1", "CH-2026", "CH-", "PETICIÓN", "A%"))
                assertThatThrownBy(() -> numeracion.guardar("PQRSF-CH", malo, "a", null)).hasMessageContaining("solo letras");

            numeracion.guardar("PQRSF-CH", "PQRSF-CH", "a", null); // guardar sin cambios no mueve la cuenta
            assertThat(radicar.apply("dos")).isEqualTo("PQRSF-CH-" + anio + "-00002");

            numeracion.guardar("PQRSF-CH", " siau-ch ", "a", null); // cambian las letras; el número sigue en el que iba
            String nueva = radicar.apply("cuatro");
            assertThat(nueva).isEqualTo("SIAU-CH-" + anio + "-00003");
            assertThat(numeracion.listar().get(1).siguiente()).isEqualTo("CH-REI-" + anio + "-00001");

            // La respuesta de la persona sobre esa PQRSF no se toma como una nueva; un número de otra entidad sí
            llega("marta@prueba.co", "Re: queja " + nueva, "Sigo con la queja", Map.of(), null);
            llega("marta@prueba.co", "Queja EPS-" + anio + "-00022", "Tengo una queja", Map.of(), null);
            buzon.revisar();
            assertThat(correos.listar(false)).extracting("asunto").containsExactly("Queja EPS-" + anio + "-00022");

            // El año siguiente arranca en 1, con el prefijo nuevo
            assertThat(new org.springframework.transaction.support.TransactionTemplate(transacciones).<String>execute(x ->
                    numeracion.siguiente("PQRSF-CH", anio + 1, p -> java.util.Optional.empty(), c -> false))).isEqualTo("SIAU-CH-" + (anio + 1) + "-00001");
        } finally {
            var s = series.findById("PQRSF-CH").orElseThrow();
            s.configurar(null, 1, anio);
            series.save(s);
        }
    }

    @Test
    void sePuedenAgregarActivarYEliminarConsecutivos() throws Exception {
        int anio = java.time.Year.now(java.time.ZoneId.of("America/Bogota")).getValue();
        java.util.function.Supplier<String> radicar = () -> {
            try {
                return correos.aceptar(correos.importar(null, "Tengo una queja " + java.util.UUID.randomUUID(), "jefe@prueba.co", null, null).id(), "jefe@prueba.co", null, null).getConsecutivo();
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
        };
        assertThatThrownBy(() -> numeracion.crear("OTRO", "NUEVO", false, "a", null)).hasMessageContaining("módulo");
        assertThatThrownBy(() -> numeracion.crear("PQRSF-CH", "PQRSF-CH", false, "a", null)).hasMessageContaining("Ya hay un consecutivo");
        assertThatThrownBy(() -> numeracion.crear("PQRSF-CH", "CH-SAT", false, "a", null)).hasMessageContaining("otro módulo");

        java.util.function.Supplier<List<String>> activas = () -> numeracion.listar().stream()
                .filter(s -> s.modulo().equals("PQRSF") && s.activo()).map(s -> s.prefijo()).toList();
        java.util.function.Function<String, String> elegir = base -> new org.springframework.transaction.support.TransactionTemplate(transacciones)
                .execute(t -> numeracion.siguienteCon(base, "PQRSF-CH", pqrsf::findMayorConsecutivo, c -> pqrsf.findByConsecutivo(c).isPresent()));

        // Creada inactiva no se puede usar. Al activarla las demás siguen activas, y la web y el correo siguen con la principal
        var nueva = numeracion.crear("PQRSF-CH", "siau", false, "a", null);
        try {
            assertThat(nueva.activo()).isFalse();
            assertThatThrownBy(() -> elegir.apply(nueva.base())).hasMessageContaining("ya no está activo");
            numeracion.cambiarEstado(nueva.base(), true, "a", null);
            var otra = numeracion.crear("PQRSF-CH", "OTRA", true, "a", null);
            assertThat(activas.get()).containsExactly("PQRSF-CH", "SIAU", "OTRA");
            assertThat(radicar.get()).startsWith("PQRSF-CH-");
            assertThat(elegir.apply(nueva.base())).isEqualTo("SIAU-" + anio + "-00001");
            assertThat(elegir.apply("")).startsWith("PQRSF-CH-");
            assertThatThrownBy(() -> elegir.apply("CH-REI")).hasMessageContaining("ya no está activo");

            // La principal es la que usa el correo; no se desactiva ni se elimina, así el módulo nunca queda sin número
            assertThat(numeracion.hacerPrincipal(nueva.base(), "a", null).principal()).isTrue();
            assertThat(activas.get()).containsExactly("PQRSF-CH", "SIAU", "OTRA");
            assertThat(radicar.get()).isEqualTo("SIAU-" + anio + "-00001");
            assertThat(radicar.get()).isEqualTo("SIAU-" + anio + "-00002");
            assertThatThrownBy(() -> numeracion.cambiarEstado(nueva.base(), false, "a", null)).hasMessageContaining("principal");
            assertThatThrownBy(() -> numeracion.eliminar(nueva.base(), "a", null)).hasMessageContaining("principal");
            numeracion.cambiarEstado("PQRSF-CH", false, "a", null);
            assertThat(activas.get()).containsExactly("SIAU", "OTRA");
            assertThat(numeracion.hacerPrincipal("PQRSF-CH", "a", null).activo()).isTrue();
            assertThatThrownBy(() -> numeracion.eliminar("PQRSF-CH", "a", null)).hasMessageContaining("original");

            // Con números entregados no se elimina; sin usar, sí
            assertThatThrownBy(() -> numeracion.eliminar(nueva.base(), "a", null)).hasMessageContaining("déjelo inactivo");
            assertThatThrownBy(() -> numeracion.guardar("CH-REI", "OTRA", "a", null)).hasMessageContaining("otro módulo");
            numeracion.eliminar(otra.base(), "a", null);
            assertThat(numeracion.listar()).extracting("prefijo").containsExactly("PQRSF-CH", "SIAU", "CH-REI", "TUT-CH", "CH-SAT", "CH");
        } finally {
            series.findByModulo("PQRSF-CH").forEach(series::delete);
        }
    }

    /** Una base de la versión anterior: la agregada activa era la que se usaba, y al arrancar lo sigue siendo. */
    @Test
    void laNumeracionQueSeUsabaSigueSiendoLaPrincipal() {
        var antes = new co.clinicalhouse.pqrsf.model.SerieConsecutivo("PQRSF-CH_9", "PQRSF-CH");
        antes.configurar("VIEJA", 1, 2020);
        antes.setActivo(true);
        series.save(antes);
        try {
            numeracion.inicializar();
            assertThat(numeracion.listar()).filteredOn(s -> s.principal() && s.modulo().equals("PQRSF")).extracting("prefijo").containsExactly("VIEJA");
        } finally {
            series.findByModulo("PQRSF-CH").forEach(series::delete);
        }
    }

    @Test
    void elPrefijoNoTieneLargoFijo() throws Exception {
        String largo = "PETICIONES-QUEJAS-RECLAMOS-SUGERENCIAS-FELICITACIONES-CLINICAL-HOUSE";
        // Una base creada antes, con la columna corta: al arrancar se amplía
        bd.execute("alter table pqrsf alter column consecutivo set data type varchar(30)");
        assertThatThrownBy(() -> numeracion.crear("PQRSF-CH", largo, true, "a", null)).hasMessageContaining("no cabe");
        numeracion.ampliarColumnas();
        try {
            for (String prefijo : List.of("Q", largo)) {
                numeracion.hacerPrincipal(numeracion.crear("PQRSF-CH", prefijo, true, "a", null).base(), "a", null);
                var c = correos.importar(null, "Tengo una queja con prefijo " + prefijo, "jefe@prueba.co", null, null);
                assertThat(correos.aceptar(c.id(), "jefe@prueba.co", null, null).getConsecutivo()).startsWith(prefijo + "-").endsWith("-00001");
            }
        } finally {
            series.findByModulo("PQRSF-CH").forEach(series::delete);
        }
    }

    @Test
    void lasEncuestasAnterioresQuedanNumeradasPorAnio() {
        encuestas.deleteAll();
        for (String fecha : List.of("2026-12-30T10:00:00", "2025-03-01T10:00:00", "2026-01-05T10:00:00", "2027-01-01T00:01:00")) encuestas.save(encuesta(fecha));
        satisfaccion.numerarAnteriores();
        satisfaccion.numerarAnteriores(); // al reiniciar no cambia nada
        assertThat(encuestas.findAll()).extracting(co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion::getConsecutivo)
                .containsExactly("CH-SAT-2026-00002", "CH-SAT-2025-00001", "CH-SAT-2026-00001", "CH-SAT-2027-00001");
        assertThat(transaccion.<String>execute(t -> consecutivos.siguiente("CH-SAT", 2026, encuestas::findMayorConsecutivo, encuestas::existsByConsecutivo)))
                .isEqualTo("CH-SAT-2026-00003");
        encuestas.deleteAll();
    }

    /** Encuesta con lo obligatorio lleno. */
    private static co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion encuesta(String fecha) {
        var e = new co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion();
        var campos = new org.springframework.beans.BeanWrapperImpl(e);
        for (var p : campos.getPropertyDescriptors()) {
            if (p.getPropertyType() == String.class && p.getWriteMethod() != null && !p.getName().matches("consecutivo|origen")) campos.setPropertyValue(p.getName(), "x");
        }
        e.setPaciente(co.clinicalhouse.pqrsf.model.NombrePersona.de("Lima", "Mora", "Rosa", "María", "del paciente"));
        e.setFechaRegistro(java.time.LocalDateTime.parse(fecha));
        return e;
    }
}
