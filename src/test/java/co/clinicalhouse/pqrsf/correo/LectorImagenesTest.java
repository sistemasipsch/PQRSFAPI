package co.clinicalhouse.pqrsf.correo;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Documentos que son una imagen. Usa el reconocimiento de Windows o, en Linux, Tesseract; donde no lo haya, se omite. */
class LectorImagenesTest {

    static BufferedImage hoja(double grados, String... renglones) {
        BufferedImage i = new BufferedImage(1700, 2200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = i.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1700, 2200);
        g.rotate(Math.toRadians(grados), 850, 1100);
        g.setColor(new Color(40, 40, 40));
        g.setFont(new Font("Arial", Font.PLAIN, 34));
        int y = 200;
        for (String r : renglones) g.drawString(r, 150, y += 60);
        g.dispose();
        return i;
    }

    static byte[] escaneado(BufferedImage... hojas) throws Exception {
        try (PDDocument d = new PDDocument()) {
            for (BufferedImage h : hojas) {
                PDPage p = new PDPage(PDRectangle.LETTER);
                d.addPage(p);
                try (PDPageContentStream c = new PDPageContentStream(d, p)) {
                    c.drawImage(LosslessFactory.createFromImage(d, h), 0, 0, p.getMediaBox().getWidth(), p.getMediaBox().getHeight());
                }
            }
            ByteArrayOutputStream s = new ByteArrayOutputStream();
            d.save(s);
            return s.toByteArray();
        }
    }

    @Test
    void leeUnaCartaEscaneadaYTorcida() throws Exception {
        byte[] pdf = escaneado(hoja(1.5, "Señores Clinical House", "Paciente: Luis Mora Ruiz", "Cédula de ciudadanía: 88.111.222", "Teléfono: 315 444 5566",
                "Dirección: Calle 10 # 20-30 barrio Centro", "EPS: Sanitas", "No le hicieron la terapia física del martes."));
        LectorAnexos.Contenido c = LectorAnexos.abrir("carta.pdf", pdf);
        assumeFalse(c.palabras().isEmpty(), "Windows sin reconocimiento de texto en español");
        assertThat(c.escaneado()).isTrue();
        String texto = RadicacionCorreoService.comoTexto(c.palabras());
        Map<String, String> d = FormularioPqrsf.leerTexto(texto);
        assertThat(d).as(texto).containsEntry("pacPrimerNombre", "Luis").containsEntry("pacPrimerApellido", "Mora").containsEntry("pacSegundoApellido", "Ruiz")
                .containsEntry("pacNumeroDocumento", "88111222").containsEntry("pacTelefono", "+57 3154445566").containsEntry("pacEntidad", "Sanitas");
        assertThat(d.get("pacDireccion")).contains("Calle 10", "20-30");
    }

    /** El mismo formato PSIAU-FO-05, pero impreso y escaneado. */
    @Test
    void leeElFormatoEscaneado() throws Exception {
        BufferedImage hoja;
        try (PDDocument d = Loader.loadPDF(FormularioPqrsfTest.recurso("formato-queja.pdf"))) {
            hoja = new PDFRenderer(d).renderImageWithDPI(0, 200);
        }
        List<Palabra> palabras = LectorAnexos.leer("f.pdf", escaneado(hoja));
        assumeFalse(palabras.isEmpty(), "Windows sin reconocimiento de texto en español");
        Map<String, String> digital = new java.util.LinkedHashMap<>(FormularioPqrsf.leerFormato(LectorAnexos.leer("f.pdf", FormularioPqrsfTest.recurso("formato-queja.pdf"))));
        digital.remove("medioRespuesta");
        assertThat(FormularioPqrsf.leerFormato(palabras)).as(RadicacionCorreoService.comoTexto(palabras)).containsAllEntriesOf(digital);
    }

    /** Foto del formato impreso: un poco torcida, con sombra y comprimida como la envía un celular. */
    @Test
    void leeUnaFotoDelFormato() throws Exception {
        BufferedImage foto;
        try (PDDocument d = Loader.loadPDF(FormularioPqrsfTest.recurso("formato-reclamo.pdf"))) {
            BufferedImage hoja = new PDFRenderer(d).renderImageWithDPI(0, 170);
            foto = new BufferedImage(hoja.getWidth(), hoja.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = foto.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setColor(new Color(225, 222, 215));
            g.fillRect(0, 0, foto.getWidth(), foto.getHeight());
            g.rotate(Math.toRadians(-0.8), foto.getWidth() / 2.0, foto.getHeight() / 2.0);
            g.drawImage(hoja, 0, 0, null);
            g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0, 0, 0, 0), foto.getWidth(), foto.getHeight(), new Color(0, 0, 0, 60)));
            g.fillRect(0, 0, foto.getWidth(), foto.getHeight());
            g.dispose();
        }
        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(foto, "jpg", jpg);
        LectorAnexos.Contenido leido = LectorAnexos.abrir("foto.jpg", jpg.toByteArray());
        List<Palabra> palabras = leido.palabras();
        assumeFalse(palabras.isEmpty(), "Windows sin reconocimiento de texto en español");
        Map<String, String> digital = new java.util.LinkedHashMap<>(FormularioPqrsf.leerFormato(LectorAnexos.leer("f.pdf", FormularioPqrsfTest.recurso("formato-reclamo.pdf"))));
        digital.keySet().removeAll(List.of("respMunicipio", "descripcionPeticion"));
        // Tesseract parte «Laureles» en esta foto tan pequeña
        if (!System.getProperty("os.name").startsWith("Windows")) digital.remove("respBarrio");
        // Un número puede salir mal en una foto, pero nunca sin avisar
        String numero = FormularioPqrsf.leerFormato(palabras).get("pacNumeroDocumento");
        if (!digital.remove("pacNumeroDocumento").equals(numero)) assertThat(leido.dudosos()).contains(numero);
        assertThat(FormularioPqrsf.leerFormato(palabras)).as(RadicacionCorreoService.comoTexto(palabras)).containsAllEntriesOf(digital);
    }
}
