package co.clinicalhouse.pqrsf.correo;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** El formato impreso del buzón físico, en blanco y lleno. */
@EnabledOnOs(OS.WINDOWS)
class FormatoImpresoTest {

    @Test
    void elFormatoEnBlancoNoInventaDatos() throws Exception {
        LectorAnexos.Contenido c = LectorAnexos.abrir("f.pdf", FormularioPqrsfTest.recurso("formato-impreso-blanco.pdf"));
        assumeTrue(!c.palabras().isEmpty(), "Este Windows no tiene reconocimiento de texto en español");
        assertThat(c.impreso()).isNotNull();
        assertThat(c.impreso().datos()).isEmpty();
    }

    @Test
    void leeLasCasillasYLasEquis() throws Exception {
        for (double giro : new double[]{0, 1.5}) {
            LectorAnexos.Contenido c = LectorAnexos.abrir("f.pdf", LectorImagenesTest.escaneado(lleno(giro)));
            assumeTrue(!c.palabras().isEmpty(), "Este Windows no tiene reconocimiento de texto en español");
            assertThat(c.impreso().datos()).as("girado " + giro)
                    .containsEntry("tipoPeticion", "(R) Reclamo").containsEntry("pacPoblacion", "Adulto Mayor").containsEntry("medioRespuesta", "C")
                    .containsEntry("pacTipoDocumento", "Cedula Ciudadanía").containsEntry("famTipoDocumento", "Tarjeta de Identidad")
                    .containsEntry("pacNumeroDocumento", "43111222").containsEntry("famNumeroDocumento", "37222111")
                    .containsEntry("pacPrimerApellido", "DIAZ").containsEntry("pacPrimerNombre", "ROSA").containsEntry("famPrimerNombre", "MARTA")
                    .containsEntry("pacRegimen", "Régimen Subsidiado").containsEntry("pacEntidad", "Nueva EPS");
            // La letra corrida se reconoce a medias: se llena lo que se entiende y se pide revisarla
            assertThat(c.impreso().datos().get("descripcionPeticion")).contains("nadie");
        }
    }

    @Test
    void otraCartaNoSeTomaPorElFormato() throws Exception {
        assertThat(LectorAnexos.abrir("c.pdf", LectorImagenesTest.escaneado(LectorImagenesTest.hoja(0, "Primer Apellido: Mora", "Segundo Nombre: Luis",
                "Dirección Domicilio: Calle 10", "Presento un reclamo."))).impreso()).isNull();
    }

    private static BufferedImage lleno(double giro) throws Exception {
        BufferedImage hoja;
        try (var d = Loader.loadPDF(FormularioPqrsfTest.recurso("formato-impreso-blanco.pdf"))) {
            hoja = new PDFRenderer(d).renderImageWithDPI(0, 200, ImageType.RGB);
        }
        double k = hoja.getWidth() / 952.0;
        BufferedImage r = new BufferedImage(hoja.getWidth(), hoja.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = r.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, r.getWidth(), r.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.rotate(Math.toRadians(giro), r.getWidth() / 2.0, r.getHeight() / 2.0);
        g.drawImage(hoja, 0, 0, null);
        g.setColor(new Color(25, 35, 110));
        g.setFont(new Font("Arial", Font.PLAIN, (int) (13 * k)));
        Object[][] escrito = {{"ROJAS", 80, 343}, {"LIMA", 360, 346}, {"MARTA", 570, 347}, {"X", 500, 372}, {"37222111", 720, 408}, {"3001112233", 735, 431},
                {"DIAZ", 90, 480}, {"LIMA", 360, 483}, {"ROSA", 570, 485}, {"X", 368, 512}, {"43111222", 720, 551}, {"3001112233", 728, 573},
                {"Subsidiado", 243, 615}, {"Nueva EPS", 395, 615}, {"X", 340, 649}, {"X", 563, 729}, {"X", 199, 1005},
                {"No han llevado los medicamentos y", 60, 784}, {"nadie contesta el telefono", 60, 801}};
        for (Object[] o : escrito) g.drawString((String) o[0], (float) ((int) o[1] * k), (float) ((int) o[2] * k));
        g.dispose();
        return r;
    }
}
