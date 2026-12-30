package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ReporteDatosDTO;
import co.clinicalhouse.pqrsf.model.*;
import co.clinicalhouse.pqrsf.repository.*;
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
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Los datos de los reportes: tiempos de respuesta, periodo, sedes y permisos. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:reportes;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas", "logging.file.name=target/pruebas-reportes.log",
        "app.storage.upload-dir=target/adjuntos-reportes", "app.alertas.habilitadas=false", "app.mail.enabled=false", "app.correo-entrante.habilitado=false"})
@AutoConfigureMockMvc
class ReportesTest {

    private static final LocalDateTime INICIO = LocalDateTime.of(2026, 3, 10, 9, 0);

    @Autowired ReporteDatosService reportes;
    @Autowired PqrsfRepository pqrsfs;
    @Autowired TrazaPqrsfRepository trazas;
    @Autowired ReintegroRepository reintegros;
    @Autowired EncuestaSatisfaccionRepository encuestas;
    @Autowired TutelaRepository tutelas;
    @Autowired TipoTutelaRepository tipos;
    @Autowired SedeRepository sedes;
    @Autowired UsuarioRepository usuarios;
    @Autowired PermisoService permisos;
    @Autowired JwtTokenProvider tokens;
    @Autowired JdbcTemplate bd;
    @Autowired ObjectMapper json;
    @Autowired MockMvc mvc;

    @BeforeEach
    void vaciar() {
        List.of("traza_pqrsf", "pqrsf", "reintegro_trazas", "reintegros", "encuestas_satisfaccion", "tutela_trazas", "tutelas").forEach(t -> bd.update("DELETE FROM " + t));
        for (String s : List.of("Norte", "Sur")) if (sedes.findByNombreIgnoreCase(s).isEmpty()) sedes.save(new Sede(s, null));
    }

    private Pqrsf pqrsf(String numero, String tipo, String sede, LocalDateTime radicada, String estado) {
        Pqrsf p = new Pqrsf();
        p.setConsecutivo(numero);
        p.setFechaRecepcion(radicada.toLocalDate());
        p.setFechaRadicacion(radicada);
        p.setSede(sede);
        p.setArea("Farmacia");
        p.setResponsableAsignado("Ana");
        p.setEstado(estado);
        p.setFamPrimerApellido("Secreto");
        p.setFamSegundoApellido("Dato");
        p.setFamPrimerNombre("Dato");
        p.setFamTipoDocumento("CC");
        p.setFamNumeroDocumento("123");
        p.setFamEmail("a@prueba.co");
        p.setFamDireccion("Dato");
        p.setFamTelefono("300");
        p.setPacPrimerApellido("Secreto");
        p.setPacSegundoApellido("Dato");
        p.setPacPrimerNombre("Dato");
        p.setPacTipoDocumento("CC");
        p.setPacNumeroDocumento("123");
        p.setPacEmail("a@prueba.co");
        p.setPacDireccion("Dato");
        p.setPacTelefono("300");
        p.setPacRegimen("Dato");
        p.setPacEntidad("EPS SURA");
        p.setPacPoblacion("Dato");
        p.setTipoSolicitud(tipo);
        p.setDescripcion("Dato");
        p.setMedioRespuesta("C");
        return pqrsfs.save(p);
    }

    private void mover(Pqrsf p, String de, String a, LocalDateTime cuando) {
        TrazaPqrsf t = trazas.save(new TrazaPqrsf(p, de, a, "Movimiento", "ana@prueba.co"));
        bd.update("UPDATE traza_pqrsf SET fecha_registro = ? WHERE id = ?", cuando, t.getId());
    }

    private void otrosModulos() {
        Reintegro r = new Reintegro();
        r.setConsecutivo("REI-1");
        r.setFechaRecepcion(INICIO.toLocalDate());
        r.setFechaRadicacion(INICIO);
        r.setSede("Sur");
        r.setPagadorNombre("Secreto");
        r.setPagadorTipoDocumento("CC");
        r.setPagadorNumeroDocumento("123");
        r.setPagadorCorreo("a@prueba.co");
        r.setMotivo("Dato");
        r.setTitularNombre("Dato");
        r.setTitularTipoDocumento("CC");
        r.setTitularNumeroDocumento("123");
        r.setBanco("Dato");
        r.setTipoCuenta("Ahorros");
        r.setNumeroCuenta("123");
        reintegros.save(r);

        EncuestaSatisfaccion e = new EncuestaSatisfaccion();
        e.setConsecutivo("SAT-1");
        e.setFechaRegistro(INICIO);
        e.setPaciente(NombrePersona.de("Secreto", "Dato", "Persona", null, "paciente"));
        e.setDocumento("123");
        e.setTelefono("300");
        e.setEntidad("EPS SURA");
        e.setSede("Norte");
        e.setServicio("UROLOGÍA");
        e.setProfesional("Dato");
        e.setAtencionAsistencial("muy bueno");
        e.setAtencionAsistencial2("bueno");
        e.setExperienciaGlobal("buena");
        e.setRecomendaria("definitivamente si");
        e.setServicioMejorar("Dato");
        encuestas.save(e);

        for (String estado : List.of(Tutela.RADICADO, Tutela.EN_ESPERA)) {
            Tutela t = new Tutela();
            t.setEstado(estado);
            t.setTipo(tipos.findAll().get(0));
            t.setFechaRecepcion(INICIO);
            t.setFechaLimite(INICIO.plusDays(2));
            if (estado.equals(Tutela.RADICADO)) t.setFechaRadicacion(INICIO);
            t.setOrigen("MANUAL");
            t.setSede("Norte");
            tutelas.save(t);
        }
    }

    @Test
    void losTiemposSalenDeLaTrazabilidad() {
        Pqrsf rapida = pqrsf("P-1", "(Q) Queja", "Norte", INICIO, "solucionado");
        mover(rapida, null, "radicado", INICIO);
        mover(rapida, "radicado", "revisado", INICIO.plusMinutes(30));
        mover(rapida, "revisado", "solucionado", INICIO.plusHours(2));
        mover(rapida, "solucionado", "solucionado", INICIO.plusDays(9)); // una descarga posterior no cambia el tiempo
        Pqrsf tarde = pqrsf("P-2", "(P) Petición", "Norte", INICIO, "solucionado");
        mover(tarde, "radicado", "solucionado", INICIO.plusDays(30));
        pqrsf("P-3", "(P) Petición", "Sur", INICIO, "radicado");

        List<ReporteDatosDTO.PqrsfItem> l = reportes.pqrsf(null, null, null, true, true, true);
        assertThat(l).hasSize(3);
        var t = l.get(0).tiempos();
        assertThat(t.minutosRevision()).isEqualTo(30);
        assertThat(t.minutosSolucion()).isEqualTo(120);
        assertThat(t.solucionada()).isEqualTo(INICIO.plusHours(2));
        assertThat(t.aTiempo()).isTrue();
        assertThat(l.get(1).tiempos().aTiempo()).isFalse();
        assertThat(l.get(1).tiempos().minutosSolucion()).isEqualTo(30 * 24 * 60);
        // Abierta: sin tiempo de respuesta
        assertThat(l.get(2).tiempos().minutosSolucion()).isNull();
        assertThat(l.get(2).tiempos().aTiempo()).isNull();
    }

    @Test
    void elPeriodoIncluyeElUltimoDiaCompleto() {
        pqrsf("P-1", "(Q) Queja", "Norte", LocalDateTime.of(2026, 3, 1, 0, 0), "radicado");
        pqrsf("P-2", "(Q) Queja", "Norte", LocalDateTime.of(2026, 3, 31, 23, 59), "radicado");
        pqrsf("P-3", "(Q) Queja", "Norte", LocalDateTime.of(2026, 4, 1, 0, 0), "radicado");
        assertThat(reportes.pqrsf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), null, true, true, true)).hasSize(2);
        assertThat(reportes.pqrsf(null, null, Set.of("sur"), true, true, true)).isEmpty();
    }

    @Test
    void cadaRolRecibeSoloLoQuePuedeVer() throws Exception {
        pqrsf("P-1", "(Q) Queja", "Norte", INICIO, "radicado");
        pqrsf("P-2", "(Q) Queja", "Sur", INICIO, "radicado");
        otrosModulos();

        assertThat(pedir("sinreportes", Permiso.LISTAR_PQRSF).getStatus()).isEqualTo(403);

        // Solo el general, en su sede: sin sede, área ni responsable, y sin los otros módulos
        JsonNode basico = json.readTree(pedir("basico", Permiso.GENERAL_REPORTES).getContentAsString(StandardCharsets.UTF_8));
        assertThat(basico.get("pqrsf")).hasSize(1);
        assertThat(basico.at("/pqrsf/0/sede").isNull()).isTrue();
        assertThat(basico.at("/pqrsf/0/area").isNull()).isTrue();
        assertThat(basico.at("/pqrsf/0/responsableAsignado").isNull()).isTrue();
        assertThat(basico.get("reintegros").isNull()).isTrue();
        assertThat(basico.get("satisfaccion").isNull()).isTrue();
        assertThat(basico.get("tutelas").isNull()).isTrue();

        String texto = pedir("completo", Permiso.GENERAL_REPORTES, Permiso.SEDES_REPORTES, Permiso.LISTAR_REINTEGROS, Permiso.LISTAR_ENCUESTAS, Permiso.LISTAR_TUTELAS)
                .getContentAsString(StandardCharsets.UTF_8);
        JsonNode completo = json.readTree(texto);
        assertThat(completo.at("/pqrsf/0/sede").asText()).isEqualTo("Norte");
        assertThat(completo.get("reintegros")).isEmpty(); // es de la otra sede
        assertThat(completo.get("satisfaccion")).hasSize(1);
        assertThat(completo.get("tutelas")).hasSize(1); // la de la sala de espera no cuenta
        // Nunca viajan datos personales
        assertThat(texto).doesNotContain("Secreto").doesNotContain("a@prueba.co").doesNotContain("\"123\"");
    }

    private MockHttpServletResponse pedir(String nombre, Permiso... con) throws Exception {
        String rol = permisos.guardarRol(null, "Rol " + nombre, null, true, null, "a", null).getCodigo();
        permisos.guardar(rol, List.of(con).stream().map(Enum::name).toList());
        Usuario u = new Usuario(nombre, nombre + "@prueba.co", "x", rol, null);
        u.setSedes(List.of("Norte"));
        usuarios.save(u);
        return mvc.perform(get("/api/reportes/datos").header("Authorization", "Bearer " + tokens.generarToken(u.getCorreo(), rol, u.getId()))).andReturn().getResponse();
    }
}
