package co.clinicalhouse.pqrsf.correo;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.form.PDAcroForm;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.Paragraph;
import org.apache.poi.hwpf.usermodel.Range;
import org.apache.poi.hwpf.usermodel.Table;
import org.apache.poi.hwpf.usermodel.TableCell;
import org.apache.poi.hwpf.usermodel.TableRow;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Lee un anexo (PDF, .docx o .doc) y devuelve sus palabras con la posición que ocupan en la hoja. Con la posición se sabe
 * qué valor corresponde a cada casilla del formato, sin importar en qué programa se diligenció.
 */
final class LectorAnexos {

    private static final int MAX_PAGINAS = 10;
    private static final int MAX_XML_BYTES = 40 * 1024 * 1024;
    /** Separación entre hojas de un PDF: más que el alto de cualquier hoja. */
    private static final double SALTO_HOJA = 5000;

    private LectorAnexos() {}

    static boolean seLee(String nombre) {
        return nombre.toLowerCase().matches(".*\\.(pdf|docx?|png|jpe?g)$");
    }

    /** @param escaneado si el texto se reconoció en una imagen: puede traer letras o números cambiados
     * @param dudosos   números que no se leyeron con claridad
     * @param impreso   lo escrito en las casillas, si es el formato PSIAU-FO-05 impreso; null si no lo es */
    record Contenido(List<Palabra> palabras, boolean escaneado, List<String> dudosos, FormatoImpreso.Lectura impreso) {
        Contenido(List<Palabra> palabras) {
            this(palabras, false, List.of(), null);
        }
    }

    static List<Palabra> leer(String nombre, byte[] contenido) throws Exception {
        return abrir(nombre, contenido).palabras();
    }

    /** Lo ya leído, mientras el correo siga en memoria: el buzón revisa cada anexo dos veces (tutelas y PQRSF) y reconocer un escaneado tarda. */
    private static final java.util.Map<byte[], Contenido> LEIDOS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    static Contenido abrir(String nombre, byte[] contenido) throws Exception {
        Contenido c = LEIDOS.get(contenido);
        if (c == null) {
            c = leerArchivo(nombre, contenido);
            c = new Contenido(java.util.Collections.unmodifiableList(c.palabras()), c.escaneado(), c.dudosos(), c.impreso());
            LEIDOS.put(contenido, c);
        }
        return c;
    }

    private static Contenido leerArchivo(String nombre, byte[] contenido) throws Exception {
        String n = nombre.toLowerCase();
        if (n.endsWith(".pdf")) return pdf(contenido);
        if (n.endsWith(".docx")) return new Contenido(docx(contenido));
        if (n.endsWith(".doc")) return new Contenido(doc(contenido));
        if (n.matches(".*\\.(png|jpe?g)$")) {
            java.awt.image.BufferedImage foto = LectorImagenes.foto(contenido);
            return foto == null ? new Contenido(List.of()) : LectorImagenes.leer(List.of(foto), List.of(0), SALTO_HOJA);
        }
        return new Contenido(List.of());
    }

    /** Texto corrido (el mensaje del correo): cada línea es un renglón. */
    static List<Palabra> texto(String texto) {
        Lienzo lienzo = new Lienzo();
        double y = 0;
        for (String linea : texto.split("\\R")) y = lienzo.escribir(linea, 0, Double.MAX_VALUE, y, -1);
        return lienzo.palabras;
    }

    // ------------------------------------------------------------------ PDF

    private static Contenido pdf(byte[] contenido) throws IOException {
        List<Palabra> palabras = new ArrayList<>();
        try (PDDocument documento = Loader.loadPDF(contenido)) {
            // Formularios PDF rellenables: lo escrito en los campos pasa a ser texto de la hoja
            PDAcroForm formulario = documento.getDocumentCatalog().getAcroForm();
            if (formulario != null) formulario.flatten();

            PDFTextStripper lector = new PDFTextStripper() {
                @Override
                protected void writeString(String texto, List<TextPosition> letras) {
                    StringBuilder palabra = new StringBuilder();
                    TextPosition primera = null;
                    TextPosition ultima = null;
                    for (TextPosition letra : letras) {
                        String t = letra.getUnicode();
                        if (t != null && !t.isBlank()) {
                            if (primera == null) primera = letra;
                            ultima = letra;
                            palabra.append(t);
                        }
                        boolean fin = t == null || t.isBlank() || esFinDeEtiqueta(palabra);
                        if (fin && primera != null) {
                            agregar(palabra, primera, ultima);
                            palabra.setLength(0);
                            primera = null;
                        }
                    }
                    if (primera != null) agregar(palabra, primera, ultima);
                }

                private void agregar(CharSequence texto, TextPosition a, TextPosition b) {
                    double alto = Math.max(4, a.getFontSizeInPt());
                    // getYDirAdj es la línea base: el centro de las letras queda un poco más arriba
                    double y = a.getYDirAdj() - alto * 0.35 + (getCurrentPageNo() - 1) * SALTO_HOJA;
                    palabras.add(new Palabra(texto.toString(), a.getXDirAdj(), b.getXDirAdj() + b.getWidthDirAdj(), y, alto, -1));
                }
            };
            lector.setSortByPosition(true);
            lector.setEndPage(MAX_PAGINAS);
            lector.writeText(documento, new StringWriter());

            // Hojas escaneadas (casi sin texto): se convierten en imagen y se reconoce lo escrito
            List<java.awt.image.BufferedImage> imagenes = new ArrayList<>();
            List<Integer> hojas = new ArrayList<>();
            for (int i = 0; i < Math.min(MAX_PAGINAS, documento.getNumberOfPages()); i++) {
                double desde = i * SALTO_HOJA;
                if (palabras.stream().filter(p -> p.y() >= desde - 100 && p.y() < desde + SALTO_HOJA - 100).count() >= 15 || !conImagen(documento.getPage(i))) continue;
                var hoja = documento.getPage(i).getCropBox();
                float puntos = Math.min(220, 4000 * 72 / Math.max(hoja.getWidth(), hoja.getHeight()));
                imagenes.add(new PDFRenderer(documento).renderImageWithDPI(i, puntos, ImageType.GRAY));
                hojas.add(i);
            }
            Contenido leido = LectorImagenes.leer(imagenes, hojas, SALTO_HOJA);
            if (!leido.palabras().isEmpty()) {
                // El poco texto digital de esas hojas ya está en la imagen
                palabras.removeIf(p -> hojas.contains((int) Math.floor((p.y() + 100) / SALTO_HOJA)));
                palabras.addAll(leido.palabras());
                palabras.sort(java.util.Comparator.comparingInt(p -> (int) Math.floor((p.y() + 100) / SALTO_HOJA)));
                return new Contenido(palabras, true, leido.dudosos(), leido.impreso());
            }
        }
        return new Contenido(palabras);
    }

    private static boolean conImagen(PDPage hoja) {
        var recursos = hoja.getResources();
        return recursos != null && recursos.getXObjectNames().iterator().hasNext();
    }

    /** «ENTIDAD:Sura» son dos palabras: la etiqueta termina en los dos puntos. */
    private static boolean esFinDeEtiqueta(CharSequence palabra) {
        return palabra.length() > 2 && palabra.charAt(palabra.length() - 1) == ':' && Character.isLetter(palabra.charAt(palabra.length() - 2));
    }

    // ----------------------------------------------------------------- Word

    private static List<Palabra> docx(byte[] contenido) throws Exception {
        byte[] xml = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(contenido))) {
            for (ZipEntry e; xml == null && (e = zip.getNextEntry()) != null; ) {
                if (!"word/document.xml".equals(e.getName())) continue;
                xml = zip.readNBytes(MAX_XML_BYTES + 1);
                if (xml.length > MAX_XML_BYTES) throw new IOException("El documento de Word es demasiado grande.");
            }
        }
        if (xml == null) throw new IOException("El archivo no es un documento de Word válido.");

        DocumentBuilderFactory fabrica = DocumentBuilderFactory.newInstance();
        // El archivo viene de afuera: sin DOCTYPE no hay entidades externas
        fabrica.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Element raiz = fabrica.newDocumentBuilder().parse(new ByteArrayInputStream(xml)).getDocumentElement();
        Lienzo lienzo = new Lienzo();
        bloque(lienzo, raiz, 0, 540, 0, -1);
        return lienzo.palabras;
    }

    /** Escribe los párrafos y tablas que contiene un elemento, uno debajo del otro. Devuelve la altura a la que terminó. */
    private static double bloque(Lienzo lienzo, Element padre, double x, double ancho, double y, int celda) {
        for (Element e : hijos(padre)) {
            y = switch (e.getTagName()) {
                case "w:p" -> {
                    StringBuilder texto = new StringBuilder();
                    textoDe(e, texto);
                    double fin = y;
                    for (String linea : texto.toString().split("\n", -1)) fin = lienzo.escribir(linea, x, ancho, fin, celda);
                    yield fin;
                }
                case "w:tbl" -> tabla(lienzo, e, x, y);
                case "w:body", "w:sdt", "w:sdtContent", "w:ins", "w:smartTag", "w:customXml" -> bloque(lienzo, e, x, ancho, y, celda);
                default -> y;
            };
        }
        return y;
    }

    private static double tabla(Lienzo lienzo, Element tabla, double x, double y) {
        List<Double> anchos = new ArrayList<>();
        for (Element g : hijos(tabla)) {
            if ("w:tblGrid".equals(g.getTagName())) {
                for (Element c : hijos(g)) anchos.add(Math.max(10, numero(c.getAttribute("w:w"), 1500) / 20));
            }
        }
        for (Element fila : todos(tabla, "w:tr")) {
            double fin = y + Lienzo.RENGLON;
            double cx = x;
            int columna = 0;
            for (Element c : todos(fila, "w:tc")) {
                int columnas = 1;
                for (Element pr : hijos(c)) {
                    if (!"w:tcPr".equals(pr.getTagName())) continue;
                    for (Element q : hijos(pr)) {
                        if ("w:gridSpan".equals(q.getTagName())) columnas = (int) numero(q.getAttribute("w:val"), 1);
                    }
                }
                double ancho = 0;
                for (int i = 0; i < columnas; i++, columna++) ancho += columna < anchos.size() ? anchos.get(columna) : 75;
                fin = Math.max(fin, bloque(lienzo, c, cx, ancho, y, lienzo.nuevaCelda()));
                cx += ancho;
            }
            y = fin;
        }
        return y;
    }

    /** Texto de un párrafo, con las casillas de verificación y los cuadros de texto en el lugar donde están. */
    private static void textoDe(Element e, StringBuilder texto) {
        for (Element h : hijos(e)) {
            switch (h.getTagName()) {
                case "w:t" -> texto.append(h.getTextContent());
                case "w:tab" -> { if ("w:r".equals(e.getTagName())) texto.append('\t'); }
                case "w:br", "w:cr" -> texto.append('\n');
                case "w:noBreakHyphen" -> texto.append('-');
                // Símbolos de Wingdings: casilla marcada o vacía
                case "w:sym" -> texto.append(switch (h.getAttribute("w:char").toUpperCase()) {
                    case "F0FE", "F0FD", "F078", "F0FC", "F0FB", "F054", "F053" -> " ☒ ";
                    case "F0A8", "F06F", "F071", "F0A3" -> " ☐ ";
                    default -> "";
                });
                // Casilla antigua: marcada si w:checked (o el valor inicial) no es 0
                case "w:checkBox" -> {
                    String valor = "0";
                    for (Element v : hijos(h)) {
                        if (v.getTagName().matches("w:(default|checked)")) valor = v.hasAttribute("w:val") ? v.getAttribute("w:val") : "1";
                    }
                    texto.append(valor.matches("0|false") ? " ☐ " : " ☒ ");
                }
                case "w:p" -> {
                    texto.append(' ');
                    textoDe(h, texto);
                    texto.append(' ');
                }
                case "w:pPr", "w:rPr", "w:sdtPr", "mc:Fallback", "w:del", "w:instrText" -> { }
                default -> textoDe(h, texto);
            }
        }
    }

    private static List<Palabra> doc(byte[] contenido) throws IOException {
        Lienzo lienzo = new Lienzo();
        double y = 0;
        try (HWPFDocument documento = new HWPFDocument(new ByteArrayInputStream(contenido))) {
            Range rango = documento.getRange();
            for (int i = 0; i < rango.numParagraphs(); i++) {
                Paragraph p = rango.getParagraph(i);
                if (!p.isInTable()) {
                    y = lienzo.escribir(limpio(p.text()), 0, 540, y, -1);
                    continue;
                }
                Table tabla = rango.getTable(p);
                for (int f = 0; f < tabla.numRows(); f++) {
                    TableRow fila = tabla.getRow(f);
                    double fin = y + Lienzo.RENGLON;
                    double x = 0;
                    for (int c = 0; c < fila.numCells(); c++) {
                        TableCell celda = fila.getCell(c);
                        double ancho = Math.max(10, celda.getWidth() / 20.0);
                        int id = lienzo.nuevaCelda();
                        double yc = y;
                        for (int k = 0; k < celda.numParagraphs(); k++) yc = lienzo.escribir(limpio(celda.getParagraph(k).text()), x, ancho, yc, id);
                        fin = Math.max(fin, yc);
                        x += ancho;
                    }
                    y = fin;
                }
                i += Math.max(0, tabla.numParagraphs() - 1);
            }
        }
        return lienzo.palabras;
    }

    /** Sin marcas internas de Word (fin de celda, campos…). */
    private static String limpio(String texto) {
        return texto.replaceAll("[\\x07\\r\\n]", "").replaceAll("[\\x00-\\x08\\x0B-\\x1F]", " ");
    }

    // ------------------------------------------------------------------ XML

    private static List<Element> hijos(Element e) {
        List<Element> lista = new ArrayList<>();
        for (Node n = e.getFirstChild(); n != null; n = n.getNextSibling()) if (n instanceof Element h) lista.add(h);
        return lista;
    }

    /** Filas de una tabla o celdas de una fila, también las que están dentro de un control de contenido. */
    private static List<Element> todos(Element padre, String nombre) {
        List<Element> lista = new ArrayList<>();
        for (Element h : hijos(padre)) {
            if (nombre.equals(h.getTagName())) lista.add(h);
            else if (h.getTagName().matches("w:(sdt|sdtContent|ins|customXml)")) lista.addAll(todos(h, nombre));
        }
        return lista;
    }

    private static double numero(String valor, double porDefecto) {
        try {
            return Double.parseDouble(valor);
        } catch (NumberFormatException e) {
            return porDefecto;
        }
    }

    /** Hoja en la que se acomoda el texto que no trae posiciones, con un ancho de letra aproximado. */
    private static final class Lienzo {
        static final double RENGLON = 12;
        private static final double LETRA = 5;

        final List<Palabra> palabras = new ArrayList<>();
        private int celdas;

        int nuevaCelda() {
            return celdas++;
        }

        /** Escribe una línea desde {@code x}, bajando de renglón al llegar al borde. Devuelve la altura del renglón siguiente. */
        double escribir(String linea, double x, double ancho, double y, int celda) {
            double px = x;
            for (int i = 0; i < linea.length(); ) {
                char c = linea.charAt(i);
                if (c == '\t') {
                    px = x + (Math.floor((px - x) / 36) + 1) * 36;
                    i++;
                } else if (Character.isWhitespace(c) || c == '\u00A0') {
                    px += LETRA;
                    i++;
                } else {
                    StringBuilder palabra = new StringBuilder();
                    while (i < linea.length() && !Character.isWhitespace(linea.charAt(i)) && linea.charAt(i) != '\u00A0') {
                        palabra.append(linea.charAt(i++));
                        if (esFinDeEtiqueta(palabra) && i < linea.length() && linea.charAt(i) != '/') break;
                    }
                    double largo = palabra.length() * LETRA;
                    if (px > x && px + largo > x + ancho) {
                        px = x;
                        y += RENGLON;
                    }
                    palabras.add(new Palabra(palabra.toString(), px, px + largo, y, 10, celda));
                    px += largo;
                }
            }
            return y + RENGLON;
        }
    }
}
