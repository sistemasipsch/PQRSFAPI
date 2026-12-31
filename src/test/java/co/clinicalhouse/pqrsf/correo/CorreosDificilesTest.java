package co.clinicalhouse.pqrsf.correo;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Correos como los arman de verdad los celulares, Outlook y los escáneres. Ninguno debe perder el mensaje ni un adjunto. */
class CorreosDificilesTest {

    private static final byte[] CARTA = carta();

    private static byte[] carta() {
        try {
            return FormularioPqrsfTest.word(FormularioPqrsfTest.p("Paciente: Luis Mora Ruiz"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static CorreoEntrante leer(String contenido, Charset letras) throws Exception {
        return CorreoEntrante.leer(new MimeMessage(Session.getInstance(new Properties()),
                new ByteArrayInputStream(contenido.replace("\n", "\r\n").getBytes(letras))), "<x>");
    }

    private static CorreoEntrante conParte(String encabezados, byte[] contenido) throws Exception {
        return leer("From: Ana <ana@correo.co>\nSubject: Queja\nMIME-Version: 1.0\nContent-Type: multipart/mixed; boundary=b\n\n"
                + "--b\nContent-Type: text/plain; charset=utf-8\n\nAdjunto la carta\n--b\n" + encabezados + "\nContent-Transfer-Encoding: base64\n\n"
                + Base64.getMimeEncoder().encodeToString(contenido) + "\n--b--\n", StandardCharsets.UTF_8);
    }

    private static byte[] imagen(int ancho, int alto, String formato) throws Exception {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        BufferedImage i = new BufferedImage(ancho, alto, BufferedImage.TYPE_INT_RGB);
        for (int n = 0; n < ancho * alto; n += 3) i.setRGB(n % ancho, n / ancho, n * 7919);
        javax.imageio.ImageIO.write(i, formato, s);
        return s.toByteArray();
    }

    @Test
    void unaFotoPegadaEnElMensajeEsUnAdjuntoPeroElLogoDeLaFirmaNo() throws Exception {
        String foto = "Content-Type: image/jpeg; name=\"foto.jpg\"\nContent-ID: <f1>\nContent-Disposition: inline; filename=\"foto.jpg\"";
        assertThat(conParte(foto, imagen(1200, 1600, "jpg")).anexos()).extracting(CorreoEntrante.Anexo::nombre).containsExactly("foto.jpg");
        assertThat(conParte(foto, imagen(300, 90, "jpg")).anexos()).isEmpty();
        assertThat(conParte(foto, imagen(1200, 200, "jpg")).anexos()).as("banda de la firma").isEmpty();
    }

    @Test
    void unAdjuntoSinNombreNoSePierde() throws Exception {
        assertThat(conParte("Content-Type: application/pdf\nContent-Disposition: attachment", FormularioPqrsfTest.recurso("formato-queja.pdf")).anexos())
                .extracting(CorreoEntrante.Anexo::nombre).containsExactly("adjunto-1.pdf");
        assertThat(conParte("Content-Type: image/jpeg", imagen(1200, 1600, "jpg")).anexos())
                .extracting(CorreoEntrante.Anexo::nombre).containsExactly("adjunto-1.jpg");
    }

    @Test
    void unaCodificacionDesconocidaNoDetieneElCorreo() throws Exception {
        CorreoEntrante c = leer("From: Ana <ana@correo.co>\nSubject: Queja\nMIME-Version: 1.0\nContent-Type: text/plain; charset=x-desconocida\n\nTengo una queja por la atención\n", StandardCharsets.UTF_8);
        assertThat(c.texto()).contains("Tengo una queja por la atención");
        CorreoEntrante latino = leer("From: Ana <ana@correo.co>\nSubject: Queja\nMIME-Version: 1.0\nContent-Type: text/plain; charset=iso-8859-1\nContent-Transfer-Encoding: 8bit\n\nPetición de atención\n", StandardCharsets.ISO_8859_1);
        assertThat(latino.texto()).isEqualTo("Petición de atención");
    }

    @Test
    void elAsuntoDeUnCorreoAdjuntoTambienSeLee() throws Exception {
        CorreoEntrante c = leer("From: Ana <ana@correo.co>\nSubject: Reenvio\nMIME-Version: 1.0\nContent-Type: multipart/mixed; boundary=b\n\n"
                + "--b\nContent-Type: text/plain\n\nPara su gestion\n--b\nContent-Type: message/rfc822\nContent-Disposition: attachment; filename=\"correo.eml\"\n\n"
                + "From: Juzgado <j03@cendoj.ramajudicial.gov.co>\nSubject: Notificacion admision tutela\nMIME-Version: 1.0\nContent-Type: text/plain\n\nSe notifica el auto\n--b--\n", StandardCharsets.UTF_8);
        assertThat(c.texto()).contains("Para su gestion", "Notificacion admision tutela", "j03@cendoj.ramajudicial.gov.co", "Se notifica el auto");
    }

    /** El escáner o el celular le pone otra extensión, o ninguna. */
    @Test
    void elArchivoSeReconocePorSuContenido() throws Exception {
        assertThat(LectorAnexos.leer("carta.doc", CARTA)).as("un .docx guardado como .doc").isNotEmpty();
        assertThat(LectorAnexos.seLee("documento", FormularioPqrsfTest.recurso("formato-queja.pdf"))).isTrue();
        assertThat(LectorAnexos.leer("documento", FormularioPqrsfTest.recurso("formato-queja.pdf"))).isNotEmpty();
        assertThat(LectorAnexos.leer("carta.doc", "{\\rtf1\\ansi Paciente: Luis Mora\\par Tel\\'e9fono: 3154445566}".getBytes(StandardCharsets.US_ASCII)))
                .extracting(Palabra::texto).contains("Luis", "Mora", "Teléfono:");
        assertThat(LectorAnexos.seLee("video.mp4", new byte[]{0, 0, 0, 24, 'f', 't', 'y', 'p'})).isFalse();
    }
}
