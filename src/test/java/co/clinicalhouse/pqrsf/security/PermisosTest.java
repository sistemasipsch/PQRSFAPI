package co.clinicalhouse.pqrsf.security;

import co.clinicalhouse.pqrsf.model.PermisoRol;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.CargoRepository;
import co.clinicalhouse.pqrsf.repository.PermisoRolRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Un permiso por acción: cada ruta pide el suyo, nadie da lo que no tiene y los roles anteriores conservan lo que podían hacer. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:permisos;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.modulos.tutelas=true", "app.modulos.satisfaccion-servicios=true",
        "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas", "logging.file.name=target/pruebas-permisos.log",
        "app.storage.upload-dir=target/adjuntos-permisos", "app.alertas.habilitadas=false", "app.mail.enabled=false", "app.correo-entrante.habilitado=false"})
@AutoConfigureMockMvc
class PermisosTest {

    @Autowired MockMvc mvc;
    @Autowired PermisoService permisos;
    @Autowired PermisoRolRepository filas;
    @Autowired UsuarioRepository usuarios;
    @Autowired JwtTokenProvider tokens;
    @Autowired CargoRepository cargos;

    private String rol(String nombre, Permiso... con) {
        String codigo = permisos.guardarRol(null, nombre, null, true, null, "a", null).getCodigo();
        permisos.guardar(codigo, List.of(con).stream().map(Enum::name).toList());
        return codigo;
    }

    private static Authentication sesion(String rol) {
        return new UsernamePasswordAuthenticationToken("x@prueba.co", null, List.of(new SimpleGrantedAuthority("ROLE_" + rol)));
    }

    /** Entra con un usuario real de ese rol y su token, como el panel. */
    private int estado(String rol, MockHttpServletRequestBuilder ruta) throws Exception {
        String correo = rol.toLowerCase() + "@prueba.co";
        Usuario u = usuarios.findByCorreo(correo).orElseGet(() -> {
            Usuario n = new Usuario();
            n.setNombre(rol);
            n.setCorreo(correo);
            n.setPassword("x");
            n.setRol(rol);
            n.setActivo(true);
            n.setSedes(List.of("Sede de prueba"));
            return usuarios.save(n);
        });
        return mvc.perform(ruta.header("Authorization", "Bearer " + tokens.generarToken(correo, rol, u.getId()))).andReturn().getResponse().getStatus();
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder r, String cuerpo) {
        return r.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    @Test
    void cadaAccionDelCatalogoPideSuPermiso() throws Exception {
        String nada = rol("Sin nada"), crea = rol("Solo crea", Permiso.CREAR_CARGOS), edita = rol("Solo edita", Permiso.EDITAR_CARGOS),
                activa = rol("Solo activa", Permiso.ACTIVAR_CARGOS), desactiva = rol("Solo desactiva", Permiso.DESACTIVAR_CARGOS), borra = rol("Solo borra", Permiso.ELIMINAR_CARGOS);
        String cuerpo = "{\"nombre\":\"Cargo de prueba\"}";
        for (String r : List.of(nada, edita, activa, borra)) assertThat(estado(r, json(MockMvcRequestBuilders.post("/api/config/cargos"), cuerpo))).isEqualTo(403);
        assertThat(estado(crea, json(MockMvcRequestBuilders.post("/api/config/cargos"), cuerpo))).isEqualTo(201);

        // El estado no se puede cambiar editando: tiene su permiso
        long id = idDe("Cargo de prueba");
        String cambio = "{\"nombre\":\"Cargo de prueba\",\"activo\":false}";
        for (String r : List.of(nada, crea, activa, borra)) assertThat(estado(r, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id), cambio))).isEqualTo(403);
        assertThat(estado(edita, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id), cambio))).isEqualTo(200);
        assertThat(cargos.findById(id).orElseThrow().getActivo()).isTrue();
        assertThat(estado(edita, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id + "/estado"), cambio))).isEqualTo(403);
        // Activar y desactivar son dos permisos
        assertThat(estado(activa, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id + "/estado"), cambio))).isEqualTo(403);
        assertThat(estado(desactiva, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id + "/estado"), cambio))).isEqualTo(200);
        assertThat(cargos.findById(id).orElseThrow().getActivo()).isFalse();
        assertThat(estado(desactiva, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id + "/estado"), "{\"activo\":true}"))).isEqualTo(403);
        assertThat(estado(activa, json(MockMvcRequestBuilders.put("/api/config/cargos/" + id + "/estado"), "{\"activo\":true}"))).isEqualTo(200);

        for (String r : List.of(nada, crea, edita, activa)) assertThat(estado(r, MockMvcRequestBuilders.delete("/api/config/cargos/" + id))).isEqualTo(403);
        assertThat(estado(borra, MockMvcRequestBuilders.delete("/api/config/cargos/" + id))).isEqualTo(200);
    }

    private long idDe(String nombre) { return cargos.findByNombreIgnoreCase(nombre).orElseThrow().getId(); }

    /** Datos válidos para cualquiera de las rutas: así lo único que puede rechazarlas es el permiso. */
    private static final String DATOS = "{\"nuevoEstado\":\"en proceso\",\"estado\":\"en proceso\",\"observacion\":\"Prueba de permisos\",\"comentario\":\"Prueba de permisos\","
            + "\"responsable\":\"Ana\",\"area\":\"Urgencias\",\"sede\":\"Sede\"}";

    @Test
    void sinPermisoNoSeEntraANada() throws Exception {
        String nada = rol("Vacío");
        String[] get = {"/api/pqrsf", "/api/pqrsf/exportar", "/api/pqrsf/reportes", "/api/correos", "/api/correos/pendientes", "/api/reintegros", "/api/encuestas",
                "/api/encuestas/exportar", "/api/modales", "/api/auditoria", "/api/auth/usuarios", "/api/config/consecutivos", "/api/config/alertas", "/api/config/permisos"};
        for (String r : get) assertThat(estado(nada, MockMvcRequestBuilders.get(r))).as("GET " + r).isEqualTo(403);
        for (String r : List.of("areas", "sedes", "cargos", "roles", "consecutivos")) {
            assertThat(estado(nada, json(MockMvcRequestBuilders.post("/api/config/" + r), "{}"))).as("POST " + r).isEqualTo(403);
            assertThat(estado(nada, json(MockMvcRequestBuilders.put("/api/config/" + r + "/1"), "{}"))).as("PUT " + r).isEqualTo(403);
            assertThat(estado(nada, json(MockMvcRequestBuilders.put("/api/config/" + r + "/1/estado"), "{\"activo\":true}"))).as("estado " + r).isEqualTo(403);
            assertThat(estado(nada, MockMvcRequestBuilders.delete("/api/config/" + r + "/1"))).as("DELETE " + r).isEqualTo(403);
        }
        for (String r : List.of("/api/pqrsf/1/estado", "/api/pqrsf/1/responsable", "/api/pqrsf/1/area", "/api/pqrsf/1/sede", "/api/pqrsf/1/datos", "/api/reintegros/1/estado",
                "/api/reintegros/1/responsable", "/api/reintegros/1/sede", "/api/correos/1/datos", "/api/modales/1", "/api/modales/1/estado", "/api/config/permisos",
                "/api/config/sla", "/api/config/consecutivos/PQRSF-CH/principal")) {
            assertThat(estado(nada, json(MockMvcRequestBuilders.put(r), DATOS))).as("PUT " + r).isEqualTo(403);
        }
        for (String r : List.of("aceptar", "devolver", "releer")) assertThat(estado(nada, MockMvcRequestBuilders.post("/api/correos/1/" + r))).as(r).isEqualTo(403);
        assertThat(estado(nada, json(MockMvcRequestBuilders.post("/api/correos/1/rechazar"), "{}"))).isEqualTo(403);
        for (String m : List.of("pqrsf", "reintegros")) assertThat(estado(nada, MockMvcRequestBuilders.post("/api/" + m + "/1/reenvio-aviso"))).as(m).isEqualTo(403);
        assertThat(estado(rol("Ve adjuntos", Permiso.LISTAR_PQRSF, Permiso.DETALLE_PQRSF, Permiso.ADJUNTOS_PQRSF),
                MockMvcRequestBuilders.post("/api/pqrsf/1/reenvio-aviso"))).isEqualTo(403);
        assertThat(estado(rol("Ve documentos", Permiso.LISTAR_REINTEGROS, Permiso.DETALLE_REINTEGROS, Permiso.ADJUNTOS_REINTEGROS),
                MockMvcRequestBuilders.post("/api/reintegros/1/reenvio-aviso"))).isEqualTo(403);
    }

    /** Un coordinador de sede solo hace en Usuarios las acciones que tiene. */
    @Test
    void losUsuariosTambienTienenUnPermisoPorAccion() throws Exception {
        String ve = rol("Ve usuarios", Permiso.VER_USUARIOS), borra = rol("Borra usuarios", Permiso.ELIMINAR_USUARIOS);
        String destino = rol("Rol destino");
        estado(destino, MockMvcRequestBuilders.get("/api/auth/sesion")); // crea la cuenta
        long id = usuarios.findByCorreo(destino.toLowerCase() + "@prueba.co").orElseThrow().getId();
        assertThat(estado(ve, MockMvcRequestBuilders.get("/api/auth/usuarios"))).isEqualTo(200);
        assertThat(estado(borra, MockMvcRequestBuilders.get("/api/auth/usuarios"))).isEqualTo(403);
        assertThat(estado(ve, MockMvcRequestBuilders.delete("/api/auth/usuarios/" + id))).isEqualTo(403);
        // Ni con el permiso se elimina a alguien con más permisos
        long otro = usuarios.findByCorreo(ve.toLowerCase() + "@prueba.co").orElseThrow().getId();
        assertThat(estado(borra, MockMvcRequestBuilders.delete("/api/auth/usuarios/" + otro))).isEqualTo(403);
        assertThat(estado(borra, MockMvcRequestBuilders.delete("/api/auth/usuarios/" + id))).isEqualTo(200);
    }

    /** Los usuarios de prueba son de «Sede de prueba»: con «sus sedes» no alcanzan lo de otra ni lo general. */
    @Test
    void cadaPermisoValeEnSusSedesOEnTodas() throws Exception {
        for (String s : List.of("Sede de prueba", "Otra sede")) if (sedes.findByNombreIgnoreCase(s).isEmpty()) sedes.save(new co.clinicalhouse.pqrsf.model.Sede(s, null));
        Permiso[] todos = {Permiso.VER_MODALES, Permiso.CREAR_MODALES, Permiso.EDITAR_MODALES, Permiso.ACTIVAR_MODALES, Permiso.DESACTIVAR_MODALES, Permiso.ELIMINAR_MODALES};
        String propio = rol("Modales propios", todos), total = rol("Modales todos", todos), mixto = rol("Modales mixto", Permiso.VER_MODALES, Permiso.DESACTIVAR_MODALES), sube = rol("Solo sube", Permiso.CREAR_MODALES);
        permisos.guardar(total, java.util.Arrays.stream(todos).flatMap(p -> java.util.stream.Stream.of(p.name(), p.enTodas())).toList());
        permisos.guardar(mixto, List.of("VER_MODALES", "VER_MODALES:TODAS", "DESACTIVAR_MODALES"));
        assertThat(estado(sube, modal("Sede de prueba"))).isEqualTo(403); // subirlo habilitado pide también el de habilitar

        assertThat(estado(propio, modal("Sede de prueba"))).isEqualTo(201);
        assertThat(estado(propio, modal("Otra sede"))).isEqualTo(403);
        assertThat(estado(propio, modal(null))).isEqualTo(403);
        assertThat(estado(total, modal("Otra sede"))).isEqualTo(201);
        assertThat(estado(total, modal(null))).isEqualTo(201);
        // Cada uno sigue habilitado: el general y los de cada sede no se reemplazan entre sí
        assertThat(modales.findByFormularioAndActivoTrue("PQRSF")).hasSize(3);
        assertThat(estado(total, modal("Otra sede"))).isEqualTo(201);
        assertThat(modales.findByFormularioAndActivoTrue("PQRSF")).hasSize(3);

        java.util.function.Function<String, Long> de = sede -> modales.findByFormularioAndActivoTrue("PQRSF").stream()
                .filter(m -> java.util.Objects.equals(m.getSede(), sede)).findFirst().orElseThrow().getId();
        assertThat(cuerpo(propio, "/api/modales")).contains("\"sede\":\"Sede de prueba\"", "\"sede\":null").doesNotContain("Otra sede");
        assertThat(cuerpo(mixto, "/api/modales")).contains("Otra sede");
        assertThat(estado(propio, MockMvcRequestBuilders.get("/api/modales/" + de.apply("Otra sede") + "/imagen"))).isEqualTo(403);
        String apagar = "{\"activo\":false}";
        for (String sede : java.util.Arrays.asList("Otra sede", null)) { // ve todos, pero solo cambia el estado en su sede
            assertThat(estado(mixto, json(MockMvcRequestBuilders.put("/api/modales/" + de.apply(sede) + "/estado"), apagar))).isEqualTo(403);
        }
        long suyo = de.apply("Sede de prueba");
        assertThat(estado(propio, json(MockMvcRequestBuilders.put("/api/modales/" + suyo), "{\"titulo\":\"Mío\",\"formulario\":\"PQRSF\",\"sede\":\"Otra sede\"}"))).isEqualTo(403);
        assertThat(estado(mixto, json(MockMvcRequestBuilders.put("/api/modales/" + suyo + "/estado"), apagar))).isEqualTo(200);
        assertThat(estado(propio, MockMvcRequestBuilders.delete("/api/modales/" + suyo))).isEqualTo(200);

        // Lo mismo en los catálogos por sede
        String areas = rol("Áreas propias", Permiso.CREAR_AREAS);
        assertThat(estado(areas, json(MockMvcRequestBuilders.post("/api/config/areas"), "{\"nombre\":\"Área mía\",\"sedes\":[\"Sede de prueba\"]}"))).isEqualTo(201);
        assertThat(estado(areas, json(MockMvcRequestBuilders.post("/api/config/areas"), "{\"nombre\":\"Área ajena\",\"sedes\":[\"Sede de prueba\",\"Otra sede\"]}"))).isEqualTo(403);
    }

    /** Ver la bandeja no abre la solicitud, ni sus adjuntos, ni la trazabilidad; y cada estado tiene su permiso. */
    @Test
    void gestionDePqrsfVaPorPartes() throws Exception {
        for (String s : List.of("Sede de prueba", "Otra sede")) if (sedes.findByNombreIgnoreCase(s).isEmpty()) sedes.save(new co.clinicalhouse.pqrsf.model.Sede(s, null));
        String radica = rol("Radica", Permiso.RADICAR_PQRSF), bandeja = rol("Solo bandeja", Permiso.LISTAR_PQRSF),
                detalle = rol("Abre", Permiso.LISTAR_PQRSF, Permiso.DETALLE_PQRSF), traza = rol("Traza", Permiso.LISTAR_PQRSF, Permiso.DETALLE_PQRSF, Permiso.TRAZA_PQRSF),
                revisa = rol("Revisa", Permiso.LISTAR_PQRSF, Permiso.REVISADO_PQRSF), responde = rol("Responde", Permiso.RESPONDER_CORREO);
        Pqrsf p = pqrsfs.save(solicitud());
        assertThat(p.getSede()).isEqualTo("Sede de prueba");
        String ruta = "/api/pqrsf/" + p.getId();
        assertThat(estado(radica, MockMvcRequestBuilders.get("/api/pqrsf"))).isEqualTo(403);
        assertThat(cuerpo(bandeja, "/api/pqrsf")).contains(p.getConsecutivo()).doesNotContain("Relato privado", "Nota de la traza");
        assertThat(estado(bandeja, MockMvcRequestBuilders.get(ruta))).isEqualTo(403);
        assertThat(cuerpo(detalle, ruta)).contains("Relato privado").doesNotContain("Nota de la traza");
        assertThat(cuerpo(traza, ruta)).contains("Relato privado", "Nota de la traza");
        assertThat(estado(traza, MockMvcRequestBuilders.get(ruta + "/solucion"))).isEqualTo(403);
        assertThat(cuerpo(rol("Solucion", Permiso.SOLUCION_PQRSF), ruta + "/solucion")).contains(p.getConsecutivo());
        assertThat(estado(rol("Abre reintegros", Permiso.LISTAR_REINTEGROS, Permiso.DETALLE_REINTEGROS), MockMvcRequestBuilders.get("/api/reintegros/1/solucion"))).isEqualTo(403);

        for (String e : List.of("en proceso", "solucionado", "radicado"))
            assertThat(estado(revisa, json(MockMvcRequestBuilders.put(ruta + "/estado"), "{\"nuevoEstado\":\"" + e + "\",\"observacion\":\"Prueba de permisos\"}"))).as(e).isEqualTo(403);
        assertThat(estado(revisa, json(MockMvcRequestBuilders.put(ruta + "/estado"), "{\"nuevoEstado\":\"revisado\",\"observacion\":\"Prueba de permisos\"}"))).isEqualTo(200);
        // Responder y cerrar a la vez pide los dos
        assertThat(estado(responde, MockMvcRequestBuilders.multipart(ruta + "/respuesta").param("correoDestino", "a@prueba.co").param("asunto", "Respuesta")
                .param("mensaje", "Mensaje de respuesta").param("marcarSolucionado", "true"))).isEqualTo(403);
        assertThat(pqrsfs.findById(p.getId()).orElseThrow().getEstado()).isEqualTo("revisado");
    }

    @Test
    void cadaParteDeReportesEncuestasYCorreosTieneElSuyo() throws Exception {
        String sede = rol("Reporte sede", Permiso.SEDES_REPORTES), espera = rol("Espera", Permiso.ESPERA_CORREOS), lista = rol("Lista encuestas", Permiso.LISTAR_ENCUESTAS);
        assertThat(cuerpo(sede, "/api/pqrsf/reportes")).contains("\"reportePorResponsable\":[]", "\"totalRequerimientos\":0");
        assertThat(estado(sede, MockMvcRequestBuilders.get("/api/pqrsf/exportar"))).isEqualTo(403);
        assertThat(estado(espera, MockMvcRequestBuilders.get("/api/correos"))).isEqualTo(200);
        assertThat(estado(espera, MockMvcRequestBuilders.get("/api/correos?rechazadas=true"))).isEqualTo(403);
        assertThat(estado(lista, MockMvcRequestBuilders.get("/api/encuestas"))).isEqualTo(200);
        assertThat(estado(lista, MockMvcRequestBuilders.get("/api/encuestas/resumen"))).isEqualTo(403);
    }

    @Autowired co.clinicalhouse.pqrsf.repository.PqrsfRepository pqrsfs;

    private static Pqrsf solicitud() {
        Pqrsf p = new Pqrsf();
        p.setFechaRecepcion(java.time.LocalDate.now());
        p.setConsecutivo("PQRSF-PERMISOS-1");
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
        p.setDescripcion("Relato privado del paciente");
        p.setMedioRespuesta("C");
        p.setEstado("radicado");
        p.setSede("Sede de prueba");
        p.addTraza(new co.clinicalhouse.pqrsf.model.TrazaPqrsf(p, null, "radicado", "Nota de la traza", "Ana"));
        return p;
    }

    private static MockHttpServletRequestBuilder modal(String sede) {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 0};
        var r = MockMvcRequestBuilders.multipart("/api/modales").file(new org.springframework.mock.web.MockMultipartFile("archivo", "a.png", "image/png", png));
        r.param("titulo", "Aviso").param("formulario", "PQRSF").param("activo", "true");
        if (sede != null) r.param("sede", sede);
        return r;
    }

    private String cuerpo(String rol, String ruta) throws Exception {
        estado(rol, MockMvcRequestBuilders.get(ruta)); // crea la cuenta
        Usuario u = usuarios.findByCorreo(rol.toLowerCase() + "@prueba.co").orElseThrow();
        return mvc.perform(MockMvcRequestBuilders.get(ruta).header("Authorization", "Bearer " + tokens.generarToken(u.getCorreo(), rol, u.getId())))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @Autowired co.clinicalhouse.pqrsf.repository.SedeRepository sedes;
    @Autowired co.clinicalhouse.pqrsf.repository.ModalFormularioRepository modales;

    @Test
    void nadieDaLoQueNoTiene() {
        String jefe = rol("Da permisos", Permiso.VER_PERMISOS, Permiso.EDITAR_PERMISOS, Permiso.LISTAR_PQRSF);
        String destino = rol("Destino", Permiso.VER_AUDITORIA);
        Authentication a = sesion(jefe);
        permisos.exigirCambiosPropios(a, destino, List.of("VER_AUDITORIA", "LISTAR_PQRSF")); // agrega uno suyo y no toca el otro
        assertThatThrownBy(() -> permisos.exigirCambiosPropios(a, destino, List.of("VER_AUDITORIA", "ELIMINAR_USUARIOS"))).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> permisos.exigirCambiosPropios(a, destino, List.of())).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> permisos.exigirCambiosPropios(a, jefe, List.of("EDITAR_PERMISOS", "VER_PERMISOS", "LISTAR_PQRSF", "CREAR_ROLES"))).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> permisos.exigirRolAlcanzable(a, destino)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> permisos.exigirRolAlcanzable(a, "SUPER_ADMIN")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> permisos.exigirCambiosPropios(a, destino, List.of("VER_AUDITORIA", "LISTAR_PQRSF", "LISTAR_PQRSF:TODAS"))).isInstanceOf(SecurityException.class);
        permisos.exigirRolAlcanzable(sesion("SUPER_ADMIN"), destino);
    }

    @Test
    void losRolesAnterioresConservanLoQuePodianHacer() {
        String viejo = rol("Rol viejo");
        filas.save(new PermisoRol(viejo, "VER_PQRSF"));
        for (String p : List.of("RADICAR_MANUAL", "ASIGNAR_RESPONSABLE", "EXPORTAR_REPORTES", "GESTIONAR_USUARIOS_SEDE", "RESPONDER_WHATSAPP")) filas.save(new PermisoRol(viejo, p));
        filas.save(new PermisoRol(viejo, "VER_TODAS_SEDES"));
        permisos.inicializar();
        permisos.inicializar(); // la segunda vez no cambia nada
        assertThat(permisos.permisosDe(viejo)).containsExactlyInAnyOrder(Permiso.LISTAR_PQRSF, Permiso.DETALLE_PQRSF, Permiso.ADJUNTOS_PQRSF, Permiso.DESCARGAR_ADJUNTOS_PQRSF, Permiso.SOLUCION_PQRSF, Permiso.TRAZA_PQRSF, Permiso.RADICAR_PQRSF, Permiso.RADICAR_REINTEGROS,
                Permiso.REGISTRAR_ENCUESTAS, Permiso.EDITAR_DATOS_PQRSF, Permiso.ESPERA_CORREOS, Permiso.CANCELADAS_CORREOS, Permiso.IMPORTAR_CORREOS, Permiso.COMPLETAR_CORREOS, Permiso.RELEER_CORREOS,
                Permiso.ACEPTAR_CORREOS, Permiso.CANCELAR_CORREOS, Permiso.DEVOLVER_CORREOS, Permiso.RESPONSABLE_PQRSF, Permiso.AREA_PQRSF,
                Permiso.SEDE_PQRSF, Permiso.CONSOLIDADO_REPORTES, Permiso.RESUMEN_REPORTES, Permiso.DETALLE_REPORTES, Permiso.REINTEGROS_REPORTES, Permiso.EXPORTAR_PQRSF, Permiso.EXPORTAR_REINTEGROS, Permiso.VER_USUARIOS,
                Permiso.CREAR_USUARIOS, Permiso.EDITAR_USUARIOS, Permiso.ACTIVAR_USUARIOS, Permiso.DESACTIVAR_USUARIOS, Permiso.CLAVE_USUARIOS);
        // «Ver todas las sedes» pasa a cada permiso; los de usuarios ya eran solo de sus sedes
        assertThat(permisos.enTodasLasSedes(viejo, Permiso.LISTAR_PQRSF)).isTrue();
        assertThat(permisos.enTodasLasSedes(viejo, Permiso.AREA_PQRSF)).isTrue();
        assertThat(permisos.enTodasLasSedes(viejo, Permiso.VER_USUARIOS)).isFalse();
        assertThat(permisos.codigosDeRol(viejo)).contains("LISTAR_PQRSF:TODAS").doesNotContain("VER_TODAS_SEDES", "ESPERA_CORREOS:TODAS");
        Set<String> guardados = filas.findByRol(viejo).stream().map(PermisoRol::getPermiso).collect(Collectors.toSet());
        assertThat(guardados).doesNotContain("RADICAR_MANUAL", "RESPONDER_WHATSAPP", "VER_TODAS_SEDES");
        assertThat(guardados.stream().filter(p -> !p.endsWith(":TODAS"))).hasSize(33);

        // Un permiso ya separado por sede conserva su alcance al dividirse
        String alcance = rol("Con alcance");
        for (String p : List.of("VER_PQRSF", "VER_PQRSF:TODAS", "CAMBIAR_ESTADO")) filas.save(new PermisoRol(alcance, p));
        permisos.inicializar();
        assertThat(permisos.codigosDeRol(alcance)).contains("TRAZA_PQRSF", "TRAZA_PQRSF:TODAS", "SOLUCIONADO_PQRSF").doesNotContain("SOLUCIONADO_PQRSF:TODAS");

        // Quien administraba los modales los conserva todos, aunque nadie tuviera «Ver todas las sedes»
        String modalesAntes = rol("Modales antes");
        filas.save(new PermisoRol(modalesAntes, "GESTIONAR_MODALES"));
        permisos.inicializar();
        assertThat(permisos.codigosDeRol(modalesAntes)).containsExactlyInAnyOrder("VER_MODALES", "VER_MODALES:TODAS", "CREAR_MODALES", "CREAR_MODALES:TODAS",
                "EDITAR_MODALES", "EDITAR_MODALES:TODAS", "ACTIVAR_MODALES", "ACTIVAR_MODALES:TODAS", "DESACTIVAR_MODALES", "DESACTIVAR_MODALES:TODAS",
                "ELIMINAR_MODALES", "ELIMINAR_MODALES:TODAS");
    }
}
