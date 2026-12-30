package co.clinicalhouse.pqrsf.util;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Lee las filas de un Excel (.xlsx) a medida que pasan, sin cargar el archivo completo: sirve con decenas de miles de filas. */
public final class LibroExcel {

    /** Un archivo dañino puede venir muy comprimido: hasta aquí se descomprime cada parte. */
    private static final long MAX_DESCOMPRIMIDO = 600L * 1024 * 1024;

    private LibroExcel() {}

    /**
     * Entrega cada fila como textos; una celda vacía es "" y los números van sin formato (una fecha es su número de serie).
     * {@code porFila} recibe el puesto de la fila en su hoja (la primera es 0); si devuelve false se pasa a la siguiente hoja.
     */
    public static void leer(Path archivo, BiPredicate<Integer, List<String>> porFila) {
        try (ZipFile zip = new ZipFile(archivo.toFile())) {
            List<String> textos = textos(zip);
            List<? extends ZipEntry> hojas = zip.stream()
                    .filter(e -> e.getName().matches("xl/worksheets/[^/]+\\.xml"))
                    .sorted(Comparator.comparing((ZipEntry e) -> e.getName().length()).thenComparing(ZipEntry::getName)).toList();
            if (hojas.isEmpty()) throw new IllegalArgumentException("El archivo no es un Excel (.xlsx).");
            for (ZipEntry h : hojas) hoja(zip, h, textos, porFila);
        } catch (java.util.zip.ZipException e) {
            throw new IllegalArgumentException("El archivo no es un Excel (.xlsx). En Google Sheets use Archivo → Descargar → Microsoft Excel.");
        } catch (IOException | XMLStreamException e) {
            throw new IllegalArgumentException("No se pudo leer el Excel. Descárguelo de nuevo e intente otra vez.");
        }
    }

    private static List<String> textos(ZipFile zip) throws IOException, XMLStreamException {
        List<String> lista = new ArrayList<>();
        ZipEntry e = zip.getEntry("xl/sharedStrings.xml");
        if (e == null) return lista;
        XMLStreamReader x = abrir(zip, e);
        StringBuilder t = new StringBuilder();
        while (x.hasNext()) {
            int tipo = x.next();
            if (tipo == XMLStreamConstants.START_ELEMENT) {
                if (x.getLocalName().equals("si")) t.setLength(0);
                else if (x.getLocalName().equals("t")) t.append(x.getElementText());
            } else if (tipo == XMLStreamConstants.END_ELEMENT && x.getLocalName().equals("si")) lista.add(t.toString());
        }
        return lista;
    }

    private static void hoja(ZipFile zip, ZipEntry e, List<String> textos, BiPredicate<Integer, List<String>> porFila) throws IOException, XMLStreamException {
        XMLStreamReader x = abrir(zip, e);
        List<String> fila = new ArrayList<>();
        int puesto = 0;
        int columna = 0;
        String tipoCelda = null;
        String valor = "";
        while (x.hasNext()) {
            int tipo = x.next();
            if (tipo == XMLStreamConstants.START_ELEMENT) {
                switch (x.getLocalName()) {
                    case "row" -> fila = new ArrayList<>();
                    case "c" -> {
                        String ref = x.getAttributeValue(null, "r");
                        columna = ref == null ? fila.size() : columna(ref);
                        tipoCelda = x.getAttributeValue(null, "t");
                        valor = "";
                    }
                    case "v", "t" -> valor += x.getElementText();
                    default -> { }
                }
            } else if (tipo == XMLStreamConstants.END_ELEMENT) {
                if (x.getLocalName().equals("c") && columna < 200) {
                    while (fila.size() <= columna) fila.add("");
                    fila.set(columna, texto(tipoCelda, valor, textos));
                } else if (x.getLocalName().equals("row") && !porFila.test(puesto++, fila)) return;
            }
        }
    }

    private static String texto(String tipo, String valor, List<String> textos) {
        if (valor.isEmpty()) return "";
        if ("s".equals(tipo)) return textos.get(Integer.parseInt(valor));
        if (tipo == null || "n".equals(tipo)) return new BigDecimal(valor).stripTrailingZeros().toPlainString();
        return "e".equals(tipo) ? "" : valor;
    }

    /** "AB12" → 27. */
    private static int columna(String ref) {
        int n = 0;
        for (int i = 0; i < ref.length() && Character.isLetter(ref.charAt(i)); i++) n = n * 26 + ref.charAt(i) - 'A' + 1;
        return n - 1;
    }

    private static XMLStreamReader abrir(ZipFile zip, ZipEntry e) throws IOException, XMLStreamException {
        XMLInputFactory f = XMLInputFactory.newInstance();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return f.createXMLStreamReader(new Limitado(zip.getInputStream(e)), "UTF-8");
    }

    private static final class Limitado extends FilterInputStream {
        private long leidos;

        Limitado(InputStream in) { super(in); }

        @Override
        public int read() throws IOException {
            int b = super.read();
            contar(b < 0 ? 0 : 1);
            return b;
        }

        @Override
        public int read(byte[] b, int desde, int cuantos) throws IOException {
            int n = super.read(b, desde, cuantos);
            contar(Math.max(n, 0));
            return n;
        }

        private void contar(int n) throws IOException {
            leidos += n;
            if (leidos > MAX_DESCOMPRIMIDO) throw new IOException("Demasiado grande");
        }
    }
}
