package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.config.GlobalExceptionHandler;
import co.clinicalhouse.pqrsf.correo.RadicacionCorreoService;
import co.clinicalhouse.pqrsf.dto.RespuestaCorreoDTO;
import co.clinicalhouse.pqrsf.service.PqrsfService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Las peticiones que hace la página con archivos adjuntos llegan completas al servidor. */
class EnvioConArchivosTest {

    private final Map<Class<?>, Object> piezas = new HashMap<>();
    private final UsernamePasswordAuthenticationToken jefe = new UsernamePasswordAuthenticationToken("jefe@prueba.co", null);

    private MockMvc web(Class<?> controlador) throws Exception {
        var c = controlador.getConstructors()[0];
        return MockMvcBuilders.standaloneSetup(c.newInstance(Arrays.stream(c.getParameterTypes()).map(t -> piezas.computeIfAbsent(t, Mockito::mock)).toArray()))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void laRespuestaConArchivos() throws Exception {
        MockMvc web = web(PqrsfController.class);
        Mockito.when(((PqrsfService) piezas.get(PqrsfService.class)).responderPorCorreo(any(), any(), any(), any(), any(), any()))
                .thenReturn(new co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO());
        web.perform(multipart("/api/pqrsf/7/respuesta").file(new MockMultipartFile("archivos", "a.pdf", "application/pdf", new byte[]{1}))
                .file(new MockMultipartFile("archivos", "b.pdf", "application/pdf", new byte[]{2})).param("correoDestino", "marta@prueba.co").param("asunto", "Respuesta")
                .param("mensaje", "Le respondemos su solicitud.").param("marcarSolucionado", "true").principal(jefe)).andExpect(status().isOk());
        ArgumentCaptor<RespuestaCorreoDTO> dto = ArgumentCaptor.forClass(RespuestaCorreoDTO.class);
        Mockito.verify((PqrsfService) piezas.get(PqrsfService.class)).responderPorCorreo(eq(7L), dto.capture(), argThat(l -> l.size() == 2), eq("jefe@prueba.co"), any(), any());
        assertThat(dto.getValue().isMarcarSolucionado()).isTrue();
        assertThat(dto.getValue().getMensaje()).isEqualTo("Le respondemos su solicitud.");

        web.perform(multipart("/api/pqrsf/7/respuesta").param("asunto", "").param("mensaje", "corto").principal(jefe)).andExpect(status().isBadRequest());
    }

    @Test
    void elCorreoExportado() throws Exception {
        MockMvc web = web(CorreoController.class);
        web.perform(multipart("/api/correos/interpretar").file(new MockMultipartFile("archivos", "a.eml", null, new byte[]{1})).param("texto", "").principal(jefe)).andExpect(status().isOk());
        web.perform(multipart("/api/correos/importar").param("texto", "Tengo una queja").param("datos", "{\"pacEntidad\":\"Sanitas\"}").principal(jefe)).andExpect(status().isOk());
        var servicio = (RadicacionCorreoService) piezas.get(RadicacionCorreoService.class);
        Mockito.verify(servicio).interpretar(argThat(l -> l.size() == 1), eq(""));
        Mockito.verify(servicio).importar(any(), eq("Tengo una queja"), eq(java.util.Map.of("pacEntidad", "Sanitas")), eq("jefe@prueba.co"), any(), any());
    }
}
