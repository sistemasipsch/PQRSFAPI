package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.correo.LectorAnexos.Contenido;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Lee el texto de documentos escaneados y fotos: en Windows con el reconocimiento de texto que trae el sistema, y en Linux (el servidor)
 * con Tesseract, que instala el Dockerfile. Todo pasa en este equipo: los documentos no se envían a ninguna parte. Si no hay
 * reconocimiento en español, devuelve una lista vacía.
 */
final class LectorImagenes {

    private static final Logger log = LoggerFactory.getLogger(LectorImagenes.class);
    private static final boolean WINDOWS = System.getProperty("os.name", "").startsWith("Windows");
    private static final int ESPERA_SEGUNDOS = 90;
    /** Todas las imágenes se llevan al ancho de una hoja carta, para que las distancias signifiquen lo mismo que en un PDF. */
    private static final double ANCHO_HOJA = 612;

    private static final Contenido NADA = new Contenido(List.of(), true, List.of(), null);

    private LectorImagenes() {}

    /** Palabras de varias imágenes en grises; la hoja {@code i} queda a la altura {@code hojas[i] * salto}. */
    static synchronized Contenido leer(List<BufferedImage> imagenes, List<Integer> hojas, double salto) {
        if (imagenes.isEmpty()) return NADA;
        try {
            List<BufferedImage> porLeer = new ArrayList<>();
            List<BufferedImage> limpias = new ArrayList<>();
            for (BufferedImage original : imagenes) {
                // Cada hoja se lee dos veces, sin las líneas de las casillas y con ellas: lo que se escape en una sale en la otra
                BufferedImage derecha = enderezar(sinSombras(original));
                BufferedImage limpia = sinLineas(derecha);
                limpias.add(limpia);
                porLeer.add(limpia);
                porLeer.add(derecha);
            }
            return palabras(reconocer(porLeer), limpias, java.util.stream.IntStream.range(0, limpias.size()).mapToObj(i -> porLeer.get(i * 2 + 1)).toList(), hojas, salto);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return NADA;
        } catch (IOException | RuntimeException e) {
            log.warn("No se pudo reconocer el texto de una imagen: {}", e.toString());
            return NADA;
        }
    }

    /** ¿Este equipo puede leer fotos y escaneados? Null si puede; si no, el motivo. Se revisa al arrancar, para no descubrirlo con una solicitud real. */
    static String impedimento() {
        BufferedImage prueba = new BufferedImage(700, 160, BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = prueba.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 700, 160);
        g.dispose();
        try {
            reconocer(List.of(prueba));
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "se interrumpió la revisión";
        } catch (IOException | RuntimeException e) {
            return e.getMessage();
        }
    }

    private static List<String> reconocer(List<BufferedImage> imagenes) throws IOException, InterruptedException {
        return WINDOWS ? conWindows(imagenes) : conTesseract(imagenes);
    }

    /** Las mismas líneas que entrega leer-imagenes.ps1, pero leídas con Tesseract. */
    private static List<String> conTesseract(List<BufferedImage> imagenes) throws IOException, InterruptedException {
        Path carpeta = Files.createTempDirectory("pqrsf-lectura");
        try {
            List<String> rutas = new ArrayList<>();
            for (BufferedImage im : imagenes) {
                Path archivo = carpeta.resolve(rutas.size() + ".png");
                javax.imageio.ImageIO.write(im, "png", archivo.toFile());
                rutas.add(archivo.toString());
            }
            Path lista = Files.write(carpeta.resolve("lista.txt"), rutas, StandardCharsets.UTF_8);
            Path errores = carpeta.resolve("errores.txt");
            // Latin: español y demás idiomas con este alfabeto. A diferencia del modelo «spa», reconoce bien la @ y el #
            // 11: texto suelto en cualquier parte de la hoja (casillas y tablas); no intenta adivinar columnas
            Process p = new ProcessBuilder("tesseract", lista.toString(), carpeta.resolve("salida").toString(), "-l", "Latin", "--dpi", "200", "--psm", "11", "tsv")
                    .redirectErrorStream(true).redirectOutput(errores.toFile()).start();
            p.getOutputStream().close();
            if (!p.waitFor(ESPERA_SEGUNDOS, TimeUnit.SECONDS)) {
                p.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
                throw new IOException("tardó más de " + ESPERA_SEGUNDOS + " segundos");
            }
            Path salida = carpeta.resolve("salida.tsv");
            if (p.exitValue() != 0 || !Files.exists(salida)) {
                String detalle = Files.readString(errores, StandardCharsets.ISO_8859_1);
                throw new IOException(detalle.substring(0, Math.min(300, detalle.length())));
            }
            return deTesseract(Files.readAllLines(salida, StandardCharsets.UTF_8), imagenes);
        } finally {
            borrar(carpeta);
        }
    }

    /** Un recuadro sin nada escrito se lee como «O», «(—)» o «[_]». */
    private static final java.util.regex.Pattern CASILLA_VACIA = java.util.regex.Pattern.compile("[\\[\\](){}|—–_\\-=~.,*°OoDQUCLJ]{1,5}|\\(?[a-z]{1,2}\\)");

    private static double baseDe(String[] c) {
        return new Caja(0, c[11], 0, Integer.parseInt(c[7]), 0, Integer.parseInt(c[9])).base();
    }

    /** Columnas de Tesseract: nivel, hoja, bloque, párrafo, renglón, palabra, x, y, ancho, alto, seguridad, texto. */
    static List<String> deTesseract(List<String> tsv, List<BufferedImage> imagenes) {
        java.util.Map<String, List<String[]>> renglones = new java.util.LinkedHashMap<>();
        java.util.Map<String, List<Integer>> altos = tsv.stream().map(l -> l.split("\t", 12)).filter(c -> c.length == 12 && c[0].equals("5") && c[11].trim().length() > 3)
                .collect(java.util.stream.Collectors.groupingBy(c -> c[1], java.util.stream.Collectors.mapping(c -> Integer.parseInt(c[9]), java.util.stream.Collectors.toList())));
        for (String l : tsv) {
            String[] c = l.split("\t", 12);
            if (c.length < 12 || !c[0].equals("5") || c[11].isBlank() || Double.parseDouble(c[10]) < 20 || CASILLA_VACIA.matcher(c[11].trim()).matches() && Double.parseDouble(c[10]) < 90) continue;
            // Un recuadro, con o sin X, también se lee como «E3)» o «ES»: es más alto que las letras de la hoja. La X se busca después por su forma
            List<Integer> alto = altos.getOrDefault(c[1], List.of());
            if (alto.size() > 20 && c[11].trim().length() <= 4 && !c[11].trim().matches("[xX]") && Double.parseDouble(c[10]) < 92
                    && Integer.parseInt(c[9]) > 1.45 * alto.stream().sorted().skip(alto.size() / 2).findFirst().orElse(0)) continue;
            // Letras en las que no confía: manchas y trazos
            if (c[11].trim().matches("\\D{1,2}") && Double.parseDouble(c[10]) < 50 || c[11].trim().matches("[\\p{L}\\p{Punct}&&[^@]]+") && Double.parseDouble(c[10]) < 40) continue;
            renglones.computeIfAbsent(String.join("/", c[1], c[2], c[3], c[4]), k -> new ArrayList<>()).add(c);
        }
        List<String> lineas = new ArrayList<>();
        int renglon = 0;
        for (List<String[]> palabras : renglones.values()) {
            // La referencia son las de altura normal: las que quedaron pegadas a restos de una casilla están estiradas
            List<Integer> todos = altos.getOrDefault(palabras.get(0)[1], List.of());
            double normal = 1.3 * todos.stream().sorted().skip(todos.size() / 2).findFirst().orElse(0);
            List<String[]> buenas = palabras.stream().filter(p -> Integer.parseInt(p[9]) <= normal).toList();
            if (buenas.isEmpty()) buenas = palabras;
            double base = buenas.stream().mapToDouble(LectorImagenes::baseDe).sorted().skip(buenas.size() / 2).findFirst().orElse(0);
            for (String[] c : palabras) {
                int i = Integer.parseInt(c[1]) - 1;
                // A veces mide mal la altura de una palabra y quedaría en otro renglón: todas se apoyan en el mismo
                double sobra = palabras.size() > 2 ? baseDe(c) - base : 0;
                lineas.add(String.join("\t", String.valueOf(i), String.valueOf(renglon), String.valueOf(imagenes.get(i).getWidth()),
                        String.valueOf(imagenes.get(i).getHeight()), c[6], String.valueOf(Integer.parseInt(c[7]) - sobra), c[8], c[9], c[11].trim()));
            }
            renglon++;
        }
        return lineas;
    }

    /** Pasa las imágenes por el reconocimiento de Windows. Una línea por palabra: ver leer-imagenes.ps1. */
    private static List<String> conWindows(List<BufferedImage> imagenes) throws IOException, InterruptedException {
        Path carpeta = Files.createTempDirectory("pqrsf-lectura");
        try {
            List<String> rutas = new ArrayList<>();
            for (BufferedImage im : imagenes) {
                Path archivo = carpeta.resolve(rutas.size() + ".png");
                javax.imageio.ImageIO.write(im, "png", archivo.toFile());
                rutas.add(archivo.toRealPath().toString());
            }
            Path lista = Files.write(carpeta.resolve("lista.txt"), rutas, StandardCharsets.UTF_8);
            Path programa = carpeta.resolve("leer.ps1");
            try (InputStream e = LectorImagenes.class.getResourceAsStream("/correo/leer-imagenes.ps1")) {
                Files.copy(e, programa);
            }
            Path salida = carpeta.resolve("salida.txt");
            Path errores = carpeta.resolve("errores.txt");
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", programa.toString(),
                    "-Salida", salida.toString(), "-Lista", lista.toString())
                    .redirectErrorStream(true).redirectOutput(errores.toFile()).start();
            p.getOutputStream().close();
            if (!p.waitFor(ESPERA_SEGUNDOS, TimeUnit.SECONDS)) {
                p.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
                throw new IOException("tardó más de " + ESPERA_SEGUNDOS + " segundos");
            }
            if (p.exitValue() != 0 || !Files.exists(salida)) {
                String detalle = new String(Files.readAllBytes(errores), StandardCharsets.ISO_8859_1);
                throw new IOException(detalle.substring(0, Math.min(300, detalle.length())));
            }
            return Files.readAllLines(salida, StandardCharsets.UTF_8);
        } finally {
            borrar(carpeta);
        }
    }

    /** Texto de cada imagen por separado, con sus renglones. */
    private static List<String> textos(List<BufferedImage> imagenes) throws IOException, InterruptedException {
        List<StringBuilder> textos = new ArrayList<>();
        for (int i = 0; i < imagenes.size(); i++) textos.add(new StringBuilder());
        String anterior = "";
        for (String l : reconocer(imagenes)) {
            String[] c = l.split("\t", 9);
            if (c.length < 9) continue;
            StringBuilder t = textos.get((int) Double.parseDouble(c[0]));
            if (!t.isEmpty()) t.append(anterior.equals(c[0] + "/" + c[1]) ? ' ' : '\n');
            t.append(c[8]);
            anterior = c[0] + "/" + c[1];
        }
        return textos.stream().map(StringBuilder::toString).toList();
    }

    /** Abre una foto en grises, girada como se tomó y de un tamaño que se lea bien. Null si no es una imagen válida. */
    static BufferedImage foto(byte[] original) throws IOException {
        BufferedImage im;
        try (var entrada = javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(original))) {
            var lectores = javax.imageio.ImageIO.getImageReaders(entrada);
            if (!lectores.hasNext()) return null;
            var lector = lectores.next();
            lector.setInput(entrada);
            // Una imagen gigante agotaría la memoria del servidor
            if ((long) lector.getWidth(0) * lector.getHeight(0) > 60_000_000L) return null;
            im = lector.read(0);
            lector.dispose();
        }
        int vueltas = switch (orientacion(original)) {
            case 6 -> 1;
            case 3 -> 2;
            case 8 -> 3;
            default -> 0;
        };
        boolean acostada = vueltas % 2 == 1;
        int ancho = acostada ? im.getHeight() : im.getWidth();
        int alto = acostada ? im.getWidth() : im.getHeight();
        double escala = Math.min(Math.max(Math.min(1, 2200.0 / ancho), Math.min(2, 1700.0 / ancho)), 3600.0 / Math.max(ancho, alto));
        BufferedImage gris = new BufferedImage((int) (ancho * escala), (int) (alto * escala), BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = gris.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, gris.getWidth(), gris.getHeight());
        g.translate(gris.getWidth() / 2.0, gris.getHeight() / 2.0);
        g.scale(escala, escala);
        g.rotate(Math.PI / 2 * vueltas);
        g.translate(-im.getWidth() / 2.0, -im.getHeight() / 2.0);
        g.drawImage(im, 0, 0, null);
        g.dispose();
        return gris;
    }

    /** Marca del celular (EXIF 0x0112) que indica cómo girar la foto; 1 si no la trae. */
    private static int orientacion(byte[] b) {
        for (int i = 0; i + 9 < Math.min(b.length, 4096); i++) {
            if (b[i] == 0x12 && b[i + 1] == 0x01 && b[i + 2] == 0x03 && b[i + 3] == 0) return b[i + 8];
            if (b[i] == 0x01 && b[i + 1] == 0x12 && b[i + 2] == 0 && b[i + 3] == 0x03) return b[i + 9];
        }
        return 1;
    }

    /** Lleva a blanco el papel de cada zona: una foto suele tener una esquina más oscura. */
    private static BufferedImage sinSombras(BufferedImage gris) {
        int ancho = gris.getWidth();
        int alto = gris.getHeight();
        int lado = Math.max(16, ancho / 40);
        int columnas = ancho / lado + 1;
        int filas = alto / lado + 1;
        int[] puntos = gris.getRaster().getSamples(0, 0, ancho, alto, 0, (int[]) null);
        int[][] cuenta = new int[columnas * filas][256];
        for (int i = 0; i < puntos.length; i++) cuenta[i / ancho / lado * columnas + i % ancho / lado][puntos[i]]++;
        double[] papel = new double[columnas * filas];
        for (int z = 0; z < papel.length; z++) {
            int total = java.util.Arrays.stream(cuenta[z]).sum();
            int v = 255;
            for (int suma = 0; v > 0 && (suma += cuenta[z][v]) < total * 0.2; ) v--;
            papel[z] = Math.max(90, v);
        }
        for (int i = 0; i < puntos.length; i++) {
            // Promedio entre las zonas vecinas, para que no se note el borde entre una y otra
            double cx = Math.max(0, Math.min(columnas - 1.001, (i % ancho + 0.5) / lado - 0.5));
            double cy = Math.max(0, Math.min(filas - 1.001, (i / ancho + 0.5) / lado - 0.5));
            int x = (int) cx;
            int y = (int) cy;
            int x2 = Math.min(columnas - 1, x + 1);
            int y2 = Math.min(filas - 1, y + 1);
            double fondo = (papel[y * columnas + x] * (1 - cx + x) + papel[y * columnas + x2] * (cx - x)) * (1 - cy + y)
                    + (papel[y2 * columnas + x] * (1 - cx + x) + papel[y2 * columnas + x2] * (cx - x)) * (cy - y);
            puntos[i] = (int) Math.min(255, puntos[i] * 255 / Math.max(1, fondo));
        }
        BufferedImage pareja = new BufferedImage(ancho, alto, BufferedImage.TYPE_BYTE_GRAY);
        pareja.getRaster().setSamples(0, 0, ancho, alto, 0, puntos);
        return pareja;
    }

    /** Endereza hasta 6 grados: con la hoja derecha, los renglones se separan mejor unos de otros. */
    static BufferedImage enderezar(BufferedImage gris) {
        int ancho = gris.getWidth();
        int alto = gris.getHeight();
        int[] puntos = gris.getRaster().getSamples(0, 0, ancho, alto, 0, (int[]) null);
        int paso = Math.max(1, ancho / 850);
        List<int[]> tinta = new ArrayList<>();
        for (int y = 0; y < alto; y += paso) for (int x = 0; x < ancho; x += paso) if (puntos[y * ancho + x] < 140) tinta.add(new int[]{x, y});
        double mejor = 0;
        double mayor = -1;
        for (int k = -60; k <= 60; k++) {
            double tan = Math.tan(Math.toRadians(k / 10.0));
            int[] porRenglon = new int[(alto + ancho) / paso + 2];
            for (int[] p : tinta) {
                int r = (int) ((p[1] - (p[0] - ancho / 2.0) * tan + ancho / 2.0) / paso);
                if (r >= 0 && r < porRenglon.length) porRenglon[r]++;
            }
            double contraste = 0;
            for (int r = 1; r < porRenglon.length; r++) contraste += Math.pow(porRenglon[r] - porRenglon[r - 1], 2);
            if (contraste > mayor * (k == 0 ? 0.98 : 1)) {
                mayor = contraste;
                mejor = k / 10.0;
            }
        }
        if (Math.abs(mejor) < 0.15) return gris;
        BufferedImage derecha = new BufferedImage(ancho, alto, BufferedImage.TYPE_BYTE_GRAY);
        java.awt.Graphics2D g = derecha.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, ancho, alto);
        g.rotate(Math.toRadians(-mejor), ancho / 2.0, alto / 2.0);
        g.drawImage(gris, 0, 0, null);
        g.dispose();
        return derecha;
    }

    /** Borra los bordes de casillas y tablas: encerrado entre líneas, el texto no se reconoce. Las letras no se tocan. */
    static BufferedImage sinLineas(BufferedImage gris) {
        int ancho = gris.getWidth();
        int alto = gris.getHeight();
        int largo = ancho / 42; // más que el trazo de cualquier letra
        int grueso = Math.max(4, ancho / 230);
        int[] puntos = gris.getRaster().getSamples(0, 0, ancho, alto, 0, (int[]) null);
        boolean[] oscuro = new boolean[puntos.length];
        for (int i = 0; i < puntos.length; i++) oscuro[i] = puntos[i] < 170;
        boolean[] borrar = new boolean[puntos.length];
        boolean[] verticales = new boolean[puntos.length];
        marcarLineas(oscuro, borrar, alto, ancho, ancho, 1, largo, grueso);
        marcarLineas(oscuro, verticales, ancho, alto, 1, ancho, largo, grueso);
        quitarEsquinas(oscuro, borrar, verticales, ancho, alto);
        for (int i = 0; i < borrar.length; i++) borrar[i] |= verticales[i];
        for (int y = 0; y < alto; y++) {
            for (int x = 0; x < ancho; x++) {
                if (!borrar[y * ancho + x]) continue;
                // También el borde difuminado de la línea
                for (int d = -1; d <= 1; d++) {
                    if (y + d >= 0 && y + d < alto && !(oscuro[(y + d) * ancho + x] && !borrar[(y + d) * ancho + x])) puntos[(y + d) * ancho + x] = 255;
                    if (x + d >= 0 && x + d < ancho && !(oscuro[y * ancho + x + d] && !borrar[y * ancho + x + d])) puntos[y * ancho + x + d] = 255;
                }
            }
        }
        BufferedImage limpia = new BufferedImage(ancho, alto, BufferedImage.TYPE_BYTE_GRAY);
        limpia.getRaster().setSamples(0, 0, ancho, alto, 0, puntos);
        return limpia;
    }

    /**
     * Los lados y las esquinas de una casilla quedan sueltos y se leen como «(», «1» o «J». Se borran los que tocan el borde de arriba
     * y el de abajo, o una línea horizontal y una vertical. Lo escrito dentro de la casilla no los toca.
     */
    private static void quitarEsquinas(boolean[] oscuro, boolean[] horizontales, boolean[] verticales, int ancho, int alto) {
        boolean[] vista = new boolean[oscuro.length];
        int[] pila = new int[oscuro.length];
        for (int inicio = 0; inicio < oscuro.length; inicio++) {
            if (!oscuro[inicio] || vista[inicio] || horizontales[inicio] || verticales[inicio]) continue;
            int n = 0;
            boolean tocaH = false;
            int arriba = alto;
            int abajo = 0;
            boolean tocaV = false;
            int x0 = ancho, x1 = 0, y0 = alto, y1 = 0;
            pila[n++] = inicio;
            vista[inicio] = true;
            for (int k = 0; k < n; k++) {
                int x = pila[k] % ancho;
                int y = pila[k] / ancho;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        if (x + dx < 0 || x + dx >= ancho || y + dy < 0 || y + dy >= alto) continue;
                        int q = (y + dy) * ancho + x + dx;
                        if (horizontales[q]) {
                            tocaH = true;
                            arriba = Math.min(arriba, y);
                            abajo = Math.max(abajo, y);
                        }
                        tocaV |= verticales[q];
                        if (!oscuro[q] || vista[q] || horizontales[q] || verticales[q]) continue;
                        vista[q] = true;
                        pila[n++] = q;
                    }
                }
            }
            boolean lado = tocaH && abajo - arriba > ancho / 90 && arriba <= y0 + 2 && abajo >= y1 - 2 && x1 - x0 < ancho / 80;
            boolean esquina = tocaH && tocaV && x1 - x0 < ancho / 80 && y1 - y0 < ancho / 80;
            if (lado || esquina) for (int k = 0; k < n; k++) horizontales[pila[k]] = true;
        }
    }

    /** Marca los tramos oscuros largos y delgados. {@code salto}: de un renglón al siguiente; {@code paso}: de un punto al siguiente. */
    private static void marcarLineas(boolean[] oscuro, boolean[] borrar, int renglones, int largoRenglon, int salto, int paso, int minimo, int grueso) {
        for (int r = 0; r < renglones; r++) {
            for (int i = 0; i < largoRenglon; ) {
                int inicio = i;
                while (i < largoRenglon && oscuro[r * salto + i * paso]) i++;
                if (i - inicio >= minimo) {
                    for (int k = inicio; k < i; k++) {
                        int espesor = 1;
                        for (int d = 1; d <= grueso && r - d >= 0 && oscuro[(r - d) * salto + k * paso]; d++) espesor++;
                        for (int d = 1; d <= grueso && r + d < renglones && oscuro[(r + d) * salto + k * paso]; d++) espesor++;
                        if (espesor <= grueso) borrar[r * salto + k * paso] = true;
                    }
                }
                i++;
            }
        }
    }

    /** Una palabra reconocida, en puntos de la imagen. */
    private record Caja(int renglon, String texto, double x, double y, double ancho, double alto) {
        boolean seCruza(Caja o) {
            return x < o.x + o.ancho && o.x < x + ancho && y < o.y + o.alto && o.y < y + alto;
        }

        /** Donde se apoya la palabra. Las letras que bajan (g, p, y…) no deben correrla hacia abajo. */
        double base() {
            return y + alto - (texto.matches(".*[gjpqyQ,;()].*") ? alto * 0.2 : 0);
        }
    }

    /** Qué tan torcida está la hoja, según los renglones largos (en radianes). */
    private static double inclinacion(List<Caja> cajas, double ancho) {
        java.util.Map<Integer, List<Caja>> renglones = cajas.stream().collect(java.util.stream.Collectors.groupingBy(Caja::renglon));
        List<Double> angulos = new ArrayList<>();
        for (List<Caja> r : renglones.values()) {
            Caja a = r.get(0);
            Caja b = r.get(r.size() - 1);
            if (b.x() - a.x() > ancho * 0.2) angulos.add(Math.atan2(b.base() - a.base(), b.x() + b.ancho() / 2 - a.x() - a.ancho() / 2));
        }
        return angulos.isEmpty() ? 0 : angulos.stream().sorted().skip(angulos.size() / 2).findFirst().orElse(0.0);
    }

    private static Contenido palabras(List<String> lineas, List<BufferedImage> imagenes, List<BufferedImage> conLineas, List<Integer> hojas, double salto) throws IOException, InterruptedException {
        FormatoImpreso.Lectura impreso = null;
        List<Palabra> todas = new ArrayList<>();
        List<String> dudosos = new ArrayList<>();
        for (int i = 0; i < hojas.size(); i++) {
            List<Caja> cajas = new ArrayList<>();
            List<Caja> otras = new ArrayList<>();
            double ancho = 0;
            double alto = 0;
            for (String l : lineas) {
                String[] c = l.split("\t", 9);
                if (c.length < 9 || c[8].isBlank() || (int) Double.parseDouble(c[0]) / 2 != i) continue;
                boolean segunda = Double.parseDouble(c[0]) % 2 == 1;
                ancho = Double.parseDouble(c[2]);
                alto = Double.parseDouble(c[3]);
                Caja caja = new Caja((int) Double.parseDouble(c[1]) + (segunda ? 100000 : 0), c[8], Double.parseDouble(c[4]), Double.parseDouble(c[5]),
                        Double.parseDouble(c[6]), Double.parseDouble(c[7]));
                if (segunda) otras.add(caja);
                if (!segunda || caja.texto().matches(".*[\\p{L}\\d]{2}.*") && cajas.stream().noneMatch(caja::seCruza)) cajas.add(caja);
            }
            if (cajas.isEmpty()) continue;
            // Tesseract incluye en la palabra los restos de la casilla: de las dos lecturas vale la medida más ajustada
            if (!WINDOWS) cajas.replaceAll(p -> otras.stream().filter(o -> o.alto() < p.alto() * 0.8 && o.texto().equals(p.texto()) && o.seCruza(p)).findFirst()
                    .map(o -> new Caja(p.renglon(), p.texto(), o.x(), o.y(), o.ancho(), o.alto())).orElse(p));
            // Un número en el que las dos lecturas no coinciden puede tener un dígito cambiado
            for (Caja c : cajas) {
                String n = c.texto().replaceAll("\\D", "");
                if (n.length() < 6) continue;
                boolean confirmado = c.renglon() < 100000 && otras.stream().anyMatch(o -> o.seCruza(c) && o.texto().replaceAll("\\D", "").equals(n));
                if (!confirmado) dudosos.add(n);
            }
            if (impreso == null && imagenes.get(i).getWidth() == (int) ancho) {
                impreso = FormatoImpreso.leer(conLineas.get(i), imagenes.get(i), cajas.stream().map(c -> new FormatoImpreso.Punto(Palabra.clave(c.texto()), c.x() + c.ancho() / 2, c.y() + c.alto() / 2)).toList(),
                        LectorImagenes::textos);
                if (impreso != null) impreso.numeros().forEach(dudosos::add);
            }
            double giro = -inclinacion(cajas, ancho);
            cajas.addAll(equis(imagenes.get(i), cajas, ancho, alto));

            double escala = ANCHO_HOJA / ancho;
            double letra = cajas.stream().mapToDouble(Caja::alto).sorted().skip(cajas.size() / 2).findFirst().orElse(10) * escala;
            List<Palabra> derechas = new ArrayList<>();
            for (Caja p : cajas) {
                // Hoja torcida: se endereza girando cada palabra alrededor del centro
                double dx = p.x() + p.ancho() / 2 - ancho / 2;
                double dy = p.base() - letra / escala / 2 - alto / 2;
                double x = (dx * Math.cos(giro) - dy * Math.sin(giro) + ancho / 2) * escala;
                double y = (dx * Math.sin(giro) + dy * Math.cos(giro) + alto / 2) * escala;
                double medio = p.ancho() * escala / 2;
                derechas.add(new Palabra(p.texto(), x - medio, x + medio, y, Math.max(7, letra * 1.25), -1));
            }
            for (List<Palabra> renglon : renglones(derechas, letra)) {
                double y = renglon.stream().mapToDouble(Palabra::y).average().orElse(0) + hojas.get(i) * salto;
                Palabra previa = null;
                for (Palabra p : renglon.stream().sorted(Comparator.comparingDouble(Palabra::x0)).toList()) {
                    // «Rég imen»: una palabra que se partió en dos
                    boolean partida = previa != null && p.x0() - previa.x1() < letra * 0.28 && previa.texto().matches(".*\\p{L}") && p.texto().matches("\\p{Ll}.*")
                            || previa != null && p.texto().matches("[.,;:]+");
                    if (partida) todas.remove(todas.size() - 1);
                    previa = new Palabra(partida ? previa.texto() + p.texto() : corregir(p.texto()), partida ? previa.x0() : p.x0(), p.x1(), y, p.alto(), -1);
                    todas.add(previa);
                }
            }
        }
        return new Contenido(todas, true, dudosos, impreso);
    }

    /** Confusiones frecuentes: la «l» minúscula leída como «I» mayúscula. */
    private static String corregir(String t) {
        if (t.matches("y[lI1][o0]")) return "y/o";
        if (t.startsWith("[") && t.matches("\\[\\p{L}{2,}.*")) return corregir(t.substring(1));
        if (t.matches("[Il|]")) return "1";
        if (t.matches("[Cc]a[lij1I]{2}e")) return "Calle";
        if (t.matches("\\d+[A-Za-z]?#\\d.*")) return t.replaceFirst("#", " # ");
        return t.matches("EI|AI|DeI|deI|aI|eI") ? t.replace('I', 'l') : t.startsWith("I") && t.matches("I[aeo]s?") ? "l" + t.substring(1) : t;
    }

    /** Las X sueltas en una casilla no se reconocen como texto: se buscan por su forma en lo que quedó sin leer. */
    private static List<Caja> equis(BufferedImage im, List<Caja> leidas, double anchoLeido, double altoLeido) {
        if (im.getWidth() != (int) anchoLeido || im.getHeight() != (int) altoLeido) return List.of();
        int ancho = im.getWidth();
        int alto = im.getHeight();
        double punto = ancho / ANCHO_HOJA;
        boolean[] oscuro = new boolean[ancho * alto];
        for (int y = 0; y < alto; y++) {
            for (int x = 0; x < ancho; x++) {
                int rgb = im.getRGB(x, y);
                oscuro[y * ancho + x] = ((rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255)) / 3 < 150;
            }
        }
        List<Caja> halladas = new ArrayList<>();
        int[] pila = new int[ancho * alto];
        for (int inicio = 0; inicio < oscuro.length; inicio++) {
            if (!oscuro[inicio]) continue;
            int n = 0;
            int hechos = 0;
            int x0 = ancho, x1 = 0, y0 = alto, y1 = 0;
            pila[n++] = inicio;
            oscuro[inicio] = false;
            while (hechos < n) {
                int p = pila[hechos++];
                int x = p % ancho;
                int y = p / ancho;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int q = (y + dy) * ancho + x + dx;
                        if (x + dx < 0 || x + dx >= ancho || y + dy < 0 || y + dy >= alto || !oscuro[q]) continue;
                        oscuro[q] = false;
                        pila[n++] = q;
                    }
                }
            }
            int w = x1 - x0 + 1;
            int h = y1 - y0 + 1;
            if (w < 4 * punto || h < 4 * punto || w > 18 * punto || h > 18 * punto || w > h * 2 || h > w * 2) continue;
            double cx = (x0 + x1) / 2.0;
            double cy = (y0 + y1) / 2.0;
            if (leidas.stream().anyMatch(c -> cx > c.x() - 2 && cx < c.x() + c.ancho() + 2 && cy > c.y() - 2 && cy < c.y() + c.alto() + 2)) continue;
            // Una X está abierta en la mitad de sus cuatro lados y tiene tinta en el centro y las esquinas (una S o una O, no)
            boolean abierta = true;
            boolean centro = false;
            boolean[] esquina = new boolean[4];
            for (int k = 0; k < n && abierta; k++) {
                double u = (pila[k] % ancho - x0 + 0.5) / w;
                double v = (pila[k] / ancho - y0 + 0.5) / h;
                boolean enMedioU = u > 0.42 && u < 0.58;
                boolean enMedioV = v > 0.42 && v < 0.58;
                if (enMedioU && enMedioV) centro = true;
                else if (enMedioU && (v < 0.22 || v > 0.78) || enMedioV && (u < 0.18 || u > 0.82)) abierta = false;
                if ((u < 0.3 || u > 0.7) && (v < 0.2 || v > 0.8)) esquina[(u > 0.5 ? 1 : 0) + (v > 0.5 ? 2 : 0)] = true;
            }
            if (abierta && centro && esquina[0] && esquina[1] && esquina[2] && esquina[3]) halladas.add(new Caja(-1, "X", x0, y0, w, h));
        }
        return halladas;
    }

    private static List<List<Palabra>> renglones(List<Palabra> palabras, double letra) {
        List<List<Palabra>> renglones = new ArrayList<>();
        for (Palabra p : palabras.stream().sorted(Comparator.comparingDouble(Palabra::y)).toList()) {
            List<Palabra> ultimo = renglones.isEmpty() ? null : renglones.get(renglones.size() - 1);
            if (ultimo == null || p.y() - ultimo.stream().mapToDouble(Palabra::y).average().orElse(0) > letra * (WINDOWS ? 0.35 : 0.5)) renglones.add(ultimo = new ArrayList<>());
            ultimo.add(p);
        }
        return renglones;
    }

    private static void borrar(Path carpeta) {
        if (carpeta == null) return;
        try (Stream<Path> archivos = Files.walk(carpeta)) {
            for (Path a : archivos.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(a);
        } catch (IOException e) {
            log.warn("No se pudo borrar la carpeta temporal {}", carpeta);
        }
    }
}
