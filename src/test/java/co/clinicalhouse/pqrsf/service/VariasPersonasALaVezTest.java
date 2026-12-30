package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.PqrsfRequestDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfStatusChangeDTO;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Muchas personas usando el sistema en el mismo instante, con menos conexiones a la base de datos que personas. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:alavez;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;NON_KEYWORDS=VALUE;LOCK_TIMEOUT=20000",
        "spring.datasource.username=sa", "spring.datasource.password=", "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.hikari.maximum-pool-size=4", "spring.datasource.hikari.connection-timeout=10000",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt.secret=clave-solo-para-pruebas-clave-solo-para-pruebas-clave-solo-para-pruebas",
        "logging.file.name=target/pruebas.log", "app.storage.upload-dir=target/adjuntos-prueba", "app.alertas.habilitadas=false",
        "app.mail.enabled=false", "app.correo-entrante.habilitado=false"})
@Timeout(60)
class VariasPersonasALaVezTest {

    @Autowired PqrsfService servicio;
    @Autowired AuthService cuentas;
    @Autowired UsuarioRepository usuarios;

    @Test
    void radicarALaVezNoTrabaElSistemaNiRepiteNumeros() throws Exception {
        List<PqrsfResponseDTO> radicadas = aLaVez(24, () -> servicio.radicar(solicitud(), null, "127.0.0.1", "prueba"));
        assertThat(radicadas).extracting(PqrsfResponseDTO::getConsecutivo).doesNotHaveDuplicates().hasSize(24);
    }

    @Test
    void cerrarLaMismaSolicitudALaVezLaCierraUnaSola() throws Exception {
        Long id = servicio.radicar(solicitud(), null, "127.0.0.1", "prueba").getId();
        PqrsfStatusChangeDTO cierre = new PqrsfStatusChangeDTO();
        cierre.setNuevoEstado("solucionado");
        cierre.setObservacion("Listo");
        aLaVez(12, () -> servicio.cambiarEstado(id, cierre, "jefe@prueba.co", null, null));
        assertThat(servicio.obtenerPorId(id, null, null).getTrazas()).filteredOn(t -> "solucionado".equals(t.getEstadoNuevo())).hasSize(1);
    }

    @Test
    void elCodigoDeRecuperacionSeAnulaTrasCincoIntentos() {
        String correo = "siau@clinicalhouse.co";
        String codigo = cuentas.solicitarRecuperacion(correo, null, null);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> cuentas.confirmarRecuperacion(correo, "malo", "ClaveNueva2026", null, null)).isInstanceOf(RuntimeException.class);
        }
        assertThat(usuarios.findByCorreo(correo)).get().extracting(Usuario::getCodigoRecuperacion).isNull();
        assertThatThrownBy(() -> cuentas.confirmarRecuperacion(correo, codigo, "ClaveNueva2026", null, null)).isInstanceOf(RuntimeException.class);
    }

    private static <T> List<T> aLaVez(int personas, Callable<T> accion) throws Exception {
        try (var hilos = Executors.newFixedThreadPool(personas)) {
            List<T> resultado = new ArrayList<>();
            for (Future<T> f : hilos.invokeAll(java.util.Collections.nCopies(personas, accion))) resultado.add(f.get());
            return resultado;
        }
    }

    private static PqrsfRequestDTO solicitud() {
        PqrsfRequestDTO d = new PqrsfRequestDTO();
        d.setFechaRecepcion(LocalDate.now());
        d.setFamPrimerApellido("Prueba");
        d.setFamPrimerNombre("Ana");
        d.setFamTipoDocumento("CC");
        d.setFamNumeroDocumento("1000000001");
        d.setFamDireccion("Calle 1");
        d.setFamTelefono("3000000001");
        d.setPacPrimerApellido("Prueba");
        d.setPacPrimerNombre("Luis");
        d.setPacTipoDocumento("CC");
        d.setPacNumeroDocumento("1000000002");
        d.setPacEmail("luis@prueba.co");
        d.setPacDireccion("Calle 1");
        d.setPacTelefono("3000000002");
        d.setPacRegimen("Contributivo");
        d.setPacEntidad("EPS");
        d.setPacPoblacion("Ninguna");
        d.setTipoPeticion("(Q) Queja");
        d.setDescripcionPeticion("Solicitud de prueba");
        d.setMedioRespuesta("C");
        d.setAceptaTratamientoDatos(true);
        return d;
    }
}
