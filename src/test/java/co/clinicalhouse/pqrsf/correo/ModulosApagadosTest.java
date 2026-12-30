package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.model.PermisoRol;
import co.clinicalhouse.pqrsf.model.SolicitudCorreo;
import co.clinicalhouse.pqrsf.repository.*;
import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.ConsecutivoService;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Como sale a producción: sin Tutelas ni Satisfacción de servicios. Nadie los ve y lo que envía un juzgado no se pierde. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:apagados;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas",
        "logging.file.name=target/pruebas-apagados.log", "app.storage.upload-dir=target/adjuntos-apagados", "app.alertas.habilitadas=false",
        "app.modulos.tutelas=false", "app.modulos.satisfaccion-servicios=false",
        "spring.mail.host=127.0.0.1", "spring.mail.username=sistema@prueba.co", "spring.mail.password=clave",
        "spring.mail.properties.mail.smtp.starttls.enable=false", "spring.mail.properties.mail.smtp.starttls.required=false",
        "app.mail.enabled=true", "app.mail.from=sistema@prueba.co", "app.mail.siau-chief-email=jefe@prueba.co",
        "app.correo-entrante.habilitado=true", "app.correo-entrante.protocolo=imap", "app.correo-entrante.host=127.0.0.1",
        "app.correo-entrante.usuario=jefe@prueba.co", "app.correo-entrante.clave=clave", "app.correo-entrante.remitentes=*",
        "app.correo-entrante.espera-inicial-segundos=86400"})
@Timeout(60)
class ModulosApagadosTest {

    @RegisterExtension
    static final GreenMailExtension CORREO = new GreenMailExtension(new ServerSetup[]{ServerSetupTest.SMTP, ServerSetupTest.IMAP})
            .withConfiguration(GreenMailConfiguration.aConfig().withUser("jefe@prueba.co", "clave").withUser("sistema@prueba.co", "clave")).withPerMethodLifecycle(false);

    @DynamicPropertySource
    static void puertos(DynamicPropertyRegistry r) {
        r.add("spring.mail.port", ServerSetupTest.SMTP::getPort);
        r.add("app.correo-entrante.puerto", ServerSetupTest.IMAP::getPort);
    }

    @Autowired BuzonCorreoService buzon;
    @Autowired TutelaRepository tutelas;
    @Autowired SolicitudCorreoRepository espera;
    @Autowired PqrsfRepository pqrsf;
    @Autowired PermisoService permisos;
    @Autowired PermisoRolRepository filas;
    @Autowired ConsecutivoService consecutivos;

    @BeforeEach
    void alDia() {
        buzon.revisar(); // la primera revisión solo marca desde dónde leer
        espera.deleteAll();
    }

    private void llega(String de, String asunto, String texto, boolean automatico) throws Exception {
        MimeMessage m = new MimeMessage(CORREO.getSmtp().createSession());
        MimeMessageHelper h = new MimeMessageHelper(m, false, "UTF-8");
        h.setFrom(new InternetAddress(de));
        h.setTo("jefe@prueba.co");
        h.setSubject(asunto);
        h.setText(texto);
        if (automatico) m.setHeader("Auto-Submitted", "auto-generated");
        jakarta.mail.Transport.send(m);
        buzon.revisar();
    }

    @Test
    void loDeUnJuzgadoQuedaEnLaSalaDeEsperaDePqrsf() throws Exception {
        llega("j02cm@cendoj.ramajudicial.gov.co", "Notificación tutela", """
                Se notifica el auto admisorio de la tutela.
                Radicado: 54001-41-05-002-2026-00001-00
                Accionante: María Pérez C.C. 1.090.456.789
                Se concede el término de dos (2) días para rendir informe.
                """, true);
        llega("j02cm@cendoj.ramajudicial.gov.co", "Oficio 123", "Se adjunta lo anunciado.", false);
        llega("abogado@prueba.co", "Notificación auto admisorio acción de tutela", "Radicado: 54001-41-05-002-2026-00002-00. Accionante: Ana Ruiz. Se admite la acción de tutela y se corre traslado por dos (2) días.", false);
        assertThat(espera.findAll()).hasSize(3).allSatisfy(s -> {
            assertThat(s.getEstado()).isEqualTo(SolicitudCorreo.PENDIENTE);
            assertThat(s.getMotivo()).contains("juzgado");
        });
        assertThat(tutelas.count()).isZero();
        assertThat(pqrsf.count()).isZero();
    }

    @Test
    void nadieVeLosModulosYSusPermisosSeConservan() {
        for (String rol : List.of(PermisoService.SUPER_ADMIN, PermisoService.JEFE_SIAU))
            assertThat(permisos.codigosDeRol(rol)).contains("LISTAR_PQRSF").noneMatch(c -> c.matches(".*_(TUTELAS?|SERVICIOS)(:TODAS)?"));
        assertThat(permisos.matriz().get("permisos").toString()).contains("LISTAR_PQRSF").doesNotContain("TUTELA").doesNotContain("SERVICIOS");
        assertThat(consecutivos.listar()).noneMatch(s -> s.base().startsWith("TUT"));

        permisos.guardar(PermisoService.JEFE_SIAU, List.of("LISTAR_PQRSF"));
        assertThat(permisos.codigosDeRol(PermisoService.JEFE_SIAU)).containsExactly("LISTAR_PQRSF");
        assertThat(filas.findByRol(PermisoService.JEFE_SIAU)).extracting(PermisoRol::getPermiso).contains("LISTAR_TUTELAS", "VER_SERVICIOS").doesNotContain("LISTAR_REINTEGROS");
    }
}
