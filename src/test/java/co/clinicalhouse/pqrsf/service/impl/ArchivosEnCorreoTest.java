package co.clinicalhouse.pqrsf.service.impl;

import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.PqrsfAdjunto;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** El aviso al SIAU lleva los mismos archivos que se adjuntaron en el formulario. */
class ArchivosEnCorreoTest {

    private static final long MB = 1024 * 1024;

    @TempDir Path carpeta;
    private final JavaMailSender servidor = mock(JavaMailSender.class);
    private final EmailServiceImpl correo = new EmailServiceImpl(servidor);

    @BeforeEach
    void preparar() {
        when(servidor.createMimeMessage()).thenAnswer(x -> new JavaMailSenderImpl().createMimeMessage());
        ReflectionTestUtils.setField(correo, "siauChiefEmail", "jefe@prueba.co");
        ReflectionTestUtils.setField(correo, "mailFrom", "sistema@prueba.co");
        ReflectionTestUtils.setField(correo, "mailEnabled", true);
        ReflectionTestUtils.setField(correo, "urlPublica", "http://localhost:5173");
    }

    private String archivo(String nombre, long bytes) throws Exception {
        Path p = carpeta.resolve(nombre);
        try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "rw")) {
            f.setLength(bytes);
        }
        return p.toString();
    }

    private Reintegro reintegro() {
        Reintegro r = new Reintegro();
        r.setConsecutivo("REI-1");
        r.setFechaRadicacion(LocalDateTime.of(2026, 3, 10, 9, 0));
        r.setPagadorNombre("Ana");
        r.setPagadorCorreo("ana@prueba.co");
        r.setNumeroCuenta("1234567890");
        r.setMotivo("Pago doble");
        return r;
    }

    private void con(Reintegro r, String tipo, String nombre, long bytes) throws Exception {
        r.addAdjunto(new ReintegroAdjunto(tipo, nombre, nombre, archivo(nombre, bytes), "application/pdf", bytes));
    }

    private List<MimeMessage> enviados(int cuantos) {
        ArgumentCaptor<MimeMessage> c = ArgumentCaptor.forClass(MimeMessage.class);
        verify(servidor, times(cuantos)).send(c.capture());
        return c.getAllValues();
    }

    /** Nombres de los archivos adjuntos (sin el logo, que va dentro del mensaje). */
    private static List<String> archivos(Part p) throws Exception {
        List<String> l = new ArrayList<>();
        if (p.getContent() instanceof Multipart m) {
            for (int i = 0; i < m.getCount(); i++) {
                BodyPart b = m.getBodyPart(i);
                if (Part.ATTACHMENT.equalsIgnoreCase(b.getDisposition())) l.add(b.getFileName());
                else l.addAll(archivos(b));
            }
        }
        return l;
    }

    @Test
    void elAvisoDeReintegroLlevaLosDocumentosDelFormulario() throws Exception {
        Reintegro r = reintegro();
        con(r, "CEDULA", "cedula.pdf", 2000);
        con(r, "SOPORTE_PAGO", "soporte.jpg", 3000);
        con(r, "CERTIFICACION_BANCARIA", "banco.pdf", 4000);
        correo.enviarNotificacionReintegroJefeSiau(r);

        MimeMessage m = enviados(1).get(0);
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("jefe@prueba.co");
        assertThat(archivos(m)).containsExactly("cedula.pdf", "soporte.jpg", "banco.pdf");
    }

    @Test
    void siNoCabenEnUnCorreoLleganTodosEnVarios() throws Exception {
        Reintegro r = reintegro();
        for (String n : List.of("a.pdf", "b.pdf", "c.pdf", "d.pdf", "e.pdf")) con(r, "CEDULA", n, 8 * MB);
        correo.enviarNotificacionReintegroJefeSiau(r);

        List<MimeMessage> l = enviados(3);
        assertThat(archivos(l.get(0))).containsExactly("a.pdf", "b.pdf");
        assertThat(archivos(l.get(1))).containsExactly("c.pdf", "d.pdf");
        assertThat(archivos(l.get(2))).containsExactly("e.pdf");
        assertThat(l.get(2).getSubject()).contains("REI-1").contains("correo 3 de 3");
    }

    @Test
    void unArchivoPerdidoNoFrenaElAviso() throws Exception {
        Reintegro r = reintegro();
        con(r, "CEDULA", "cedula.pdf", 2000);
        con(r, "RUT", "rut.pdf", 2000);
        Files.delete(carpeta.resolve("cedula.pdf"));
        correo.enviarNotificacionReintegroJefeSiau(r);
        assertThat(archivos(enviados(1).get(0))).containsExactly("rut.pdf");
    }

    @Test
    void elReenvioLlevaLosDocumentosYDiceCualesFaltaron() throws Exception {
        Reintegro r = reintegro();
        con(r, "CEDULA", "cedula.pdf", 2000);
        con(r, "SOPORTE_PAGO", "soporte.pdf", 2000);
        con(r, ReintegroAdjunto.RESPUESTA, "comprobante.pdf", 2000);
        Files.delete(carpeta.resolve("soporte.pdf"));

        var e = correo.reenviarAvisoReintegro(r);
        assertThat(e.destino()).isEqualTo("jefe@prueba.co");
        assertThat(e.enviados()).isEqualTo(1);
        assertThat(e.faltantes()).containsExactly("soporte.pdf");
        MimeMessage m = enviados(1).get(0);
        assertThat(m.getAllRecipients()).hasSize(1);
        assertThat(m.getAllRecipients()[0].toString()).isEqualTo("jefe@prueba.co");
        assertThat(m.getSubject()).contains("Reenvío").contains("REI-1");
        assertThat(archivos(m)).containsExactly("cedula.pdf");
    }

    @Test
    void elReenvioAvisaSiNoPudoSalir() throws Exception {
        Reintegro perdido = reintegro();
        con(perdido, "RUT", "rut.pdf", 2000);
        Files.delete(carpeta.resolve("rut.pdf"));
        assertThatThrownBy(() -> correo.reenviarAvisoReintegro(perdido)).isInstanceOf(IllegalArgumentException.class);
        verify(servidor, never()).send(any(MimeMessage.class));

        Reintegro r = reintegro();
        con(r, "CEDULA", "cedula.pdf", 2000);
        doThrow(new org.springframework.mail.MailSendException("connection failed")).when(servidor).send(any(MimeMessage.class));
        assertThatThrownBy(() -> correo.reenviarAvisoReintegro(r)).isInstanceOf(IllegalStateException.class);
        ReflectionTestUtils.setField(correo, "mailEnabled", false);
        assertThatThrownBy(() -> correo.reenviarAvisoReintegro(r)).hasMessageContaining("desactivado");
    }

    @Test
    void elSolicitanteNoRecibeLosDocumentosDeVuelta() throws Exception {
        Reintegro r = reintegro();
        con(r, "CEDULA", "cedula.pdf", 2000);
        correo.enviarReciboReintegro(r);
        assertThat(archivos(enviados(1).get(0))).isEmpty();
    }

    /** El reenvío es el mismo correo: igual contenido y asunto, con «Reenvío» delante. */
    @Test
    void laPqrsfSeReenviaCompletaTengaONoArchivos() throws Exception {
        Pqrsf p = new Pqrsf();
        p.setConsecutivo("PQRSF-1");
        p.setTipoSolicitud("(Q) Queja");
        p.setFechaRecepcion(LocalDate.of(2026, 3, 10));
        p.setFechaRadicacion(LocalDateTime.of(2026, 3, 10, 9, 0));
        p.setDescripcion("Prueba");
        assertThat(correo.reenviarAvisoPqrsf(p).enviados()).isZero();
        for (String n : List.of("queja.pdf", "respuesta.pdf")) {
            PqrsfAdjunto a = new PqrsfAdjunto();
            a.setNombreOriginal(n);
            a.setRutaAlmacenamiento(archivo(n, 2000));
            a.setTamanoBytes(2000L);
            a.setEnRespuesta(n.startsWith("respuesta"));
            p.addAdjunto(a);
        }
        assertThat(correo.reenviarAvisoPqrsf(p).enviados()).isEqualTo(1);
        correo.enviarNotificacionTrazaJefeSiau(p);
        List<MimeMessage> l = enviados(3);
        assertThat(archivos(l.get(0))).isEmpty();
        assertThat(archivos(l.get(1))).containsExactly("queja.pdf");
        assertThat(l.get(1).getSubject()).isEqualTo("Reenvío: " + l.get(2).getSubject());
    }

    @Test
    void lasPqrsfConArchivosPesadosTambienLleganCompletas() throws Exception {
        Pqrsf p = new Pqrsf();
        p.setConsecutivo("PQRSF-1");
        p.setTipoSolicitud("(Q) Queja");
        p.setFechaRecepcion(LocalDate.of(2026, 3, 10));
        p.setFechaRadicacion(LocalDateTime.of(2026, 3, 10, 9, 0));
        p.setDescripcion("Prueba");
        for (String n : List.of("a.pdf", "b.pdf")) {
            PqrsfAdjunto a = new PqrsfAdjunto();
            a.setNombreOriginal(n);
            a.setRutaAlmacenamiento(archivo(n, 9 * MB));
            a.setTamanoBytes(9 * MB);
            p.addAdjunto(a);
        }
        correo.enviarNotificacionTrazaJefeSiau(p);
        List<MimeMessage> l = enviados(2);
        assertThat(archivos(l.get(0))).containsExactly("a.pdf");
        assertThat(archivos(l.get(1))).containsExactly("b.pdf");
    }
}
