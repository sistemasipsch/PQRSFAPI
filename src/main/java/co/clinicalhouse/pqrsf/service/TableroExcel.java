package co.clinicalhouse.pqrsf.service;

import org.springframework.core.io.ClassPathResource;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Llena la plantilla {@code excel/tablero-servicios.xlsx}, hecha en Excel con sus tablas dinámicas, gráficas y filtros: aquí solo se
 * cambian los datos de la hoja «Respuestas», y Excel recalcula todo al abrir el archivo.
 */
final class TableroExcel {

    private static final ClassPathResource PLANTILLA = new ClassPathResource("excel/tablero-servicios.xlsx");
    private static final String HOJA_DATOS = "xl/worksheets/sheet4.xml";
    private static final String TABLA = "xl/tables/table1.xml";
    private static final String TEXTOS = "xl/sharedStrings.xml";
    private static final String RANGO = "A1:W21"; // el de los datos de muestra de la plantilla
    private static final LocalDateTime DIA_CERO = LocalDateTime.of(1899, 12, 30, 0, 0);
    private static final List<String> POSITIVAS = List.of("muy buena", "buena", "definitivamente si", "probablemente si");

    // Estilos de las celdas en la plantilla
    private static final int CENTRADO = 1;
    private static final int FECHA = 2;
    private static final int TEXTO = 3;

    private TableroExcel() {}

    static void escribir(OutputStream salida, long total, String descripcion, Consumer<Hoja> filas) throws IOException {
        String rango = "A1:W" + (total + 1);
        ZipOutputStream zip = new ZipOutputStream(salida); // no se cierra: la respuesta la cierra el servidor
        try (ZipInputStream plantilla = new ZipInputStream(PLANTILLA.getInputStream())) {
            for (ZipEntry e; (e = plantilla.getNextEntry()) != null; ) {
                byte[] contenido = plantilla.readAllBytes();
                zip.putNextEntry(new ZipEntry(e.getName()));
                switch (e.getName()) {
                    case TABLA -> zip.write(texto(contenido).replace(RANGO, rango).getBytes(StandardCharsets.UTF_8));
                    case TEXTOS -> zip.write(texto(contenido)
                            .replace("<t>TITULO</t>", "<t>Encuesta de satisfacción de servicios</t>")
                            .replace("<t>INFO</t>", "<t>" + xml(descripcion) + "</t>")
                            .replace("<t>AVISO</t>", "<t>Toque los filtros de la izquierda y todas las gráficas cambian. Si salen vacías, oprima «Habilitar edición» en la franja de arriba.</t>")
                            .getBytes(StandardCharsets.UTF_8));
                    case HOJA_DATOS -> {
                        String xml = texto(contenido).replace(RANGO, rango);
                        int finEncabezado = xml.indexOf("</row>") + "</row>".length();
                        Writer w = new BufferedWriter(new OutputStreamWriter(zip, StandardCharsets.UTF_8), 1 << 16);
                        w.write(xml, 0, finEncabezado);
                        filas.accept(new Hoja(w));
                        w.write(xml.substring(xml.indexOf("</sheetData>")));
                        w.flush();
                    }
                    default -> zip.write(contenido);
                }
                zip.closeEntry();
            }
        }
        zip.finish();
    }

    /** Escribe las filas en el orden de las columnas de la plantilla. */
    static final class Hoja {
        private final Writer w;
        private int n = 1;

        private Hoja(Writer w) { this.w = w; }

        void fila(LocalDateTime fecha, String[] datos, String[] respuestas, String mejorar, String gusta) {
            n++;
            StringBuilder s = new StringBuilder(1200).append("<row r=\"").append(n).append("\">");
            int c = 0;
            numero(s, c++, FECHA, Duration.between(DIA_CERO, fecha).toDays());
            celda(s, c++, TEXTO, fecha.toString().substring(0, 7));
            for (String d : datos) celda(s, c++, CENTRADO, d == null ? EncuestaServicioService.SIN_DATO : d);
            for (String r : respuestas) celda(s, c++, CENTRADO, r == null ? EncuestaServicioService.SIN_DATO : Character.toUpperCase(r.charAt(0)) + r.substring(1));
            numero(s, c++, CENTRADO, 1);
            for (String r : respuestas) { // sin respuesta queda vacía, para que no baje el promedio
                if (r != null) numero(s, c, CENTRADO, POSITIVAS.contains(r) ? 1 : 0);
                c++;
            }
            if (mejorar != null) celda(s, c, 0, mejorar);
            if (gusta != null) celda(s, c + 1, 0, gusta);
            c += 2;
            String experiencia = respuestas[3];
            numero(s, c++, CENTRADO, "muy buena".equals(experiencia) ? 1 : 0);
            numero(s, c++, CENTRADO, "buena".equals(experiencia) ? 1 : 0);
            numero(s, c, CENTRADO, experiencia != null && !POSITIVAS.contains(experiencia) ? 1 : 0);
            try {
                w.append(s.append("</row>"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void numero(StringBuilder s, int c, int estilo, long v) {
            s.append("<c r=\"").append((char) ('A' + c)).append(n).append("\" s=\"").append(estilo).append("\"><v>").append(v).append("</v></c>");
        }

        private void celda(StringBuilder s, int c, int estilo, String v) {
            s.append("<c r=\"").append((char) ('A' + c)).append(n).append("\" s=\"").append(estilo)
                    .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(xml(v)).append("</t></is></c>");
        }
    }

    private static String texto(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Sin los caracteres que Excel no admite (de control, o la mitad de un emoji cortado). */
    private static String xml(String v) {
        StringBuilder s = new StringBuilder(v.length() + 16);
        v.codePoints().forEach(p -> {
            if (p == '&') s.append("&amp;");
            else if (p == '<') s.append("&lt;");
            else if (p == '>') s.append("&gt;");
            else if (p == '\n' || p == '\t' || (p >= 0x20 && p < 0xD800) || (p > 0xDFFF && p < 0xFFFE) || p > 0xFFFF) s.appendCodePoint(p);
        });
        return s.toString();
    }
}
