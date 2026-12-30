package co.clinicalhouse.pqrsf.correo;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Correos que se sacan de Gmail y se suben o se pegan en el panel. */
class CorreoExportadoTest {

    @Test
    void entiendeElPdfDeImprimirDeGmail() {
        CorreoEntrante c = CorreoExportado.deImpresion("""
                Gmail
                Jefe SIAU <jefe@prueba.co>
                Demora en los medicamentos de mi
                mamá
                1 mensaje
                Marta Rojas <Marta@prueba.co>
                28 de diciembre de 2026, 10:15
                Para: jefe@prueba.co
                Buenos días, llevamos quince días esperando.
                Mi cédula es 37222111.
                2 archivos adjuntos
                formula.pdf
                120K
                https://mail.google.com/mail/u/0/?ik=1
                """, "x");
        assertThat(c.remitente()).isEqualTo("marta@prueba.co");
        assertThat(c.nombreRemitente()).isEqualTo("Marta Rojas");
        assertThat(c.asunto()).isEqualTo("Demora en los medicamentos de mi mamá");
        assertThat(c.texto()).isEqualTo("Buenos días, llevamos quince días esperando.\nMi cédula es 37222111.");
        assertThat(CorreoExportado.deImpresion("Señores\nIPS Clinical House\nTengo una queja\n1 mensaje", "x")).isNull();
    }

    @Test
    void entiendeElTextoPegado() throws Exception {
        CorreoEntrante c = CorreoExportado.abrir(null, "De: Marta Rojas <marta@prueba.co>\nEnviado: lunes, 28 de diciembre\nPara: jefe@prueba.co\nAsunto: Mi cita\n\nNadie me llama.\nPara: esto ya es del mensaje");
        assertThat(c.remitente()).isEqualTo("marta@prueba.co");
        assertThat(c.asunto()).isEqualTo("Mi cita");
        assertThat(c.texto()).isEqualTo("Nadie me llama.\nPara: esto ya es del mensaje");

        CorreoEntrante pantalla = CorreoExportado.abrir(null, "Marta Rojas <marta@prueba.co>\t10:15 (hace 2 horas)\npara mí\n\nNadie me llama.");
        assertThat(pantalla.nombreRemitente()).isEqualTo("Marta Rojas");
        assertThat(pantalla.texto()).isEqualTo("Nadie me llama.");

        CorreoEntrante suelto = CorreoExportado.abrir(null, "Nadie me llama.");
        assertThat(suelto.remitente()).isEmpty();
        assertThat(suelto.texto()).isEqualTo("Nadie me llama.");
        assertThat(suelto.mensajeId()).isEqualTo(CorreoExportado.abrir(null, " Nadie me llama. ").mensajeId());
    }

    @Test
    void entiendeElOriginalPegadoOEnArchivo() throws Exception {
        String original = "Message-ID: <abc@mail>\r\nFrom: Marta Rojas <marta@prueba.co>\r\nTo: jefe@prueba.co\r\nSubject: =?UTF-8?Q?Petici=C3=B3n?=\r\nMIME-Version: 1.0\r\n"
                + "Content-Type: text/plain; charset=UTF-8\r\n\r\nSolicito una cita.\r\n";
        for (CorreoEntrante c : List.of(CorreoExportado.abrir(null, original),
                CorreoExportado.abrir(List.of(new MockMultipartFile("archivos", "m.eml", null, original.getBytes(StandardCharsets.UTF_8))), null))) {
            assertThat(c.mensajeId()).isEqualTo("<abc@mail>");
            assertThat(c.asunto()).isEqualTo("Petición");
            assertThat(c.texto()).isEqualTo("Solicito una cita.");
        }
        assertThatThrownBy(() -> CorreoExportado.abrir(List.of(new MockMultipartFile("archivos", "m.msg", null, new byte[]{1})), null)).hasMessageContaining(".msg");
    }
}
