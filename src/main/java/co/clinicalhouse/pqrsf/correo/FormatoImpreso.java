package co.clinicalhouse.pqrsf.correo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Formato PSIAU-FO-05 impreso, llenado a mano y escaneado (el del buzón físico). Como la hoja siempre es la misma, no depende de que
 * las etiquetas se lean bien: con las palabras impresas que sí se reconocen se calcula cómo quedó puesta la hoja, y de ahí dónde está
 * cada casilla. Lo escrito se lee casilla por casilla, y las X se detectan por la tinta que hay adentro.
 */
final class FormatoImpreso {

    /** @param datos campo de PqrsfRequestDTO → valor
     * @param sinLeer nombres de las casillas en las que hay algo escrito que no se entendió */
    record Lectura(Map<String, String> datos, List<String> sinLeer, List<String> numeros) {}

    /** Una palabra reconocida y su centro, en puntos de la imagen. */
    record Punto(String clave, double x, double y) {}

    @FunctionalInterface
    interface Reconocedor {
        /** Texto de cada imagen, en el mismo orden. */
        List<String> leer(List<BufferedImage> imagenes) throws IOException, InterruptedException;
    }

    private record Casilla(String nombre, double x0, double y0, double x1, double y1) {}

    private static final double ANCHO = 612;
    private static final int MIN_PALABRAS = 25;
    private static final List<Casilla> CASILLAS = new ArrayList<>();
    private static final List<Punto> IMPRESAS = new ArrayList<>();

    static {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(FormatoImpreso.class.getResourceAsStream("/correo/formato-impreso.txt"), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                String[] c = l.split(" ");
                if (c.length == 6) CASILLAS.add(new Casilla(c[1], n(c[2]), n(c[3]), n(c[4]), n(c[5])));
                else if (c.length == 4) IMPRESAS.add(new Punto(c[1], n(c[2]), n(c[3])));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static double n(String v) {
        return Double.parseDouble(v);
    }

    /** Opciones que se marcan con una X: nombre en la plantilla → valor que guarda el sistema. */
    private static final Map<String, String> DOCUMENTOS = opciones("Cedula", "Cedula Ciudadanía", "Tarjeta", "Tarjeta de Identidad", "Registro", "Registro Civil",
            "Extranjeria", "Cédula de Extranjería", "Pasaporte", "Pasaporte", "Unico", "Número único de identificación personal",
            "Adulto", "Adulto sin identificación", "Menor", "Menor sin identificación", "Diplomatico", "Carnet diplomático", "Nacido", "Certificado nacido vivo",
            "Salvoconducto", "Salvoconducto", "Permanencia", "Permiso especial de permanencia", "Proteccion", "Permiso por protección personal");
    private static final Map<String, String> POBLACIONES = opciones("AdultoMayor", "Adulto Mayor", "Desmovilizado", "Desmovilizado", "LGBTIQ", "LGBTIQ+",
            "Debilidad", "Usuario con debilidad manifiesta", "Afro", "Afrodescendientes", "Indigenas", "Indígenas", "Gestante", "Mujer gestante", "Ninos", "Niños(as)",
            "Veterano", "Veterano de la fuerza pública", "Movilidad", "Movilidad reducida", "Lactantes", "Lactantes", "Desplazados", "Desplazados",
            "Adolescentes", "Adolescentes", "Victimas", "Víctimas", "Etnia", "Etnia", "Ninguno", "Ninguno");
    private static final Map<String, String> TIPOS = opciones("P", "(P) Petición", "Q", "(Q) Queja", "R", "(R) Reclamo", "S", "(S) Sugerencia", "F", "(F) Felicitación");
    private static final Map<String, String> MEDIOS = opciones("A", "A", "B", "B", "C", "C");

    private static Map<String, String> opciones(String... v) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < v.length; i += 2) m.put(v[i], v[i + 1]);
        return m;
    }

    /** Casillas en las que se escribe, y cómo se nombran al avisar que no se entendieron. */
    private static final Map<String, String> TEXTOS = opciones(
            "dia", "", "mes", "", "anio", "",
            "famPrimerApellido", "Primer apellido del familiar", "famSegundoApellido", "Segundo apellido del familiar", "famPrimerNombre", "Primer nombre del familiar",
            "famSegundoNombre", "Segundo nombre del familiar", "famNumeroDocumento", "Número de documento del familiar", "famDireccion", "Dirección del familiar",
            "famTelefono", "Teléfono del familiar",
            "pacPrimerApellido", "Primer apellido del paciente", "pacSegundoApellido", "Segundo apellido del paciente", "pacPrimerNombre", "Primer nombre del paciente",
            "pacSegundoNombre", "Segundo nombre del paciente", "pacNumeroDocumento", "Número de documento del paciente", "pacDireccion", "Dirección del paciente",
            "pacTelefono", "Teléfono del paciente", "pacEmail", "Correo electrónico del paciente", "pacRegimen", "Régimen", "pacEntidad", "EPS o entidad",
            "descripcionPeticion", "Descripción", "respDireccion", "Dirección de respuesta", "respBarrio", "Barrio", "respMunicipio", "Municipio",
            "respTelefono", "Teléfono de respuesta", "respCelular", "Celular", "respCorreo", "Correo de respuesta", "observaciones", "Observaciones", "firmaDocumento", "C.C. de la firma");

    private FormatoImpreso() {}

    /** Null si la hoja no es ese formato. {@code hoja}: en grises y derecha; {@code limpia}: la misma, sin las líneas de las casillas. */
    static Lectura leer(BufferedImage hoja, BufferedImage limpia, List<Punto> palabras, Reconocedor reconocedor) throws IOException, InterruptedException {
        double escala = limpia.getWidth() / ANCHO;
        double[][] ajuste = ajustar(palabras.stream().map(p -> new Punto(p.clave(), p.x() / escala, p.y() / escala)).toList());
        if (ajuste == null) return null;

        int ancho = limpia.getWidth();
        int alto = limpia.getHeight();
        int[] puntos = limpia.getRaster().getSamples(0, 0, ancho, alto, 0, (int[]) null);
        Map<String, Double> marcas = new LinkedHashMap<>();
        Map<String, List<BufferedImage>> recortes = new LinkedHashMap<>();
        for (Casilla c : CASILLAS) {
            boolean marca = c.nombre().contains(":");
            boolean renglones = c.nombre().matches("descripcionPeticion|observaciones|firmaDocumento|pacRegimen|pacEntidad"); // sin recuadro
            double borde = marca ? 1.6 : renglones ? 0 : 1.3;
            // Las cuatro esquinas: la hoja puede estar un poco torcida o en perspectiva
            double x0 = Math.max(mover(ajuste, c.x0(), c.y0())[0], mover(ajuste, c.x0(), c.y1())[0]) + borde;
            double x1 = Math.min(mover(ajuste, c.x1(), c.y0())[0], mover(ajuste, c.x1(), c.y1())[0]) - borde;
            double y0 = (mover(ajuste, c.x0(), c.y0())[1] + mover(ajuste, c.x1(), c.y0())[1]) / 2 + borde;
            double y1 = (mover(ajuste, c.x0(), c.y1())[1] + mover(ajuste, c.x1(), c.y1())[1]) / 2 - borde;
            int px0 = (int) Math.max(0, x0 * escala);
            int px1 = (int) Math.min(ancho, x1 * escala);
            int py0 = (int) Math.max(0, y0 * escala);
            int py1 = (int) Math.min(alto, y1 * escala);
            if (px1 - px0 < 4 || py1 - py0 < 4) continue;
            int tinta = 0;
            for (int y = py0; y < py1; y++) for (int x = px0; x < px1; x++) if (puntos[y * ancho + x] < 150) tinta++;
            if (marca) marcas.put(c.nombre(), tinta / (double) ((px1 - px0) * (py1 - py0)));
            else if (tinta > 4 * escala * escala) {
                // Cada zona se lee varias veces. En una casilla: el interior tal como está, y sin líneas y un poco más grande por si la letra
                // se salió. En los renglones: en varios tamaños, porque ninguno sirve para todas las letras
                int mas = (int) Math.round(2 * escala);
                recortes.put(c.nombre(), renglones
                        ? java.util.stream.DoubleStream.of(2, 1, 1.5).mapToObj(k -> recorte(limpia, px0, py0, px1, py1, k)).toList()
                        : List.of(recorte(hoja, px0, py0, px1, py1, 2),
                                recorte(limpia, Math.max(0, px0 - mas), Math.max(0, py0 - mas), Math.min(ancho, px1 + mas), Math.min(alto, py1 + mas), 2)));
            }
        }

        Map<String, String> datos = new LinkedHashMap<>();
        List<String> sinLeer = new ArrayList<>();
        poner(datos, "famTipoDocumento", marcada(marcas, "famT:", DOCUMENTOS, "Tipo de documento del familiar", sinLeer));
        poner(datos, "pacTipoDocumento", marcada(marcas, "pacT:", DOCUMENTOS, "Tipo de documento del paciente", sinLeer));
        poner(datos, "pacPoblacion", marcada(marcas, "pob:", POBLACIONES, "Tipo de población", sinLeer));
        poner(datos, "tipoPeticion", marcada(marcas, "tipo:", TIPOS, "Tipo de solicitud", sinLeer));
        poner(datos, "medioRespuesta", marcada(marcas, "medio:", MEDIOS, "Medio de respuesta", sinLeer));

        List<String> numeros = new ArrayList<>();
        if (!recortes.isEmpty()) {
            java.util.Iterator<String> textos = reconocedor.leer(recortes.values().stream().flatMap(List::stream).toList()).iterator();
            Map<String, List<String>> escrito = new LinkedHashMap<>();
            recortes.forEach((campo, imagenes) -> escrito.put(campo, imagenes.stream().map(i -> textos.next().trim()).toList()));
            poner(datos, "fechaRecepcion", fecha(primero(escrito, "dia"), primero(escrito, "mes"), primero(escrito, "anio")));
            escrito.forEach((campo, lecturas) -> {
                if (TEXTOS.getOrDefault(campo, "").isEmpty()) return;
                String valor = null;
                boolean distintas = false;
                for (String t : lecturas) {
                    String otra = valor(campo, t);
                    distintas |= valor != null && otra != null && !valor.equals(otra);
                    valor = mejor(campo, valor, otra);
                }
                // Un número que se lee distinto cada vez: se deja uno, pero hay que mirarlo
                if (distintas && campo.matches(".*(Documento|Telefono|Celular)")) sinLeer.add(TEXTOS.get(campo) + " (se llenó " + valor.replaceFirst("^\\+57 ", "") + ", pero no es claro)");
                if (valor == null || valor.isBlank()) {
                    // En los renglones sin recuadro la tinta puede ser del propio formato: solo la descripción se avisa siempre
                    if (!campo.matches("observaciones|firmaDocumento|pacRegimen|pacEntidad")) sinLeer.add(TEXTOS.get(campo));
                } else {
                    datos.put(campo, valor);
                    if (campo.equals("descripcionPeticion") && enPalabras(valor) < letras(valor) * 0.75) sinLeer.add("partes de la descripción");
                    if (campo.endsWith("Documento") || campo.endsWith("Telefono")) numeros.add(valor.replaceFirst("^\\+57 ", ""));
                }
            });
        }
        return new Lectura(datos, sinLeer, numeros);
    }

    private static void poner(Map<String, String> datos, String campo, String valor) {
        if (valor != null) datos.put(campo, valor);
    }

    /** La casilla con tinta. Si hay dos parecidas no se escoge: se avisa. */
    private static String marcada(Map<String, Double> marcas, String grupo, Map<String, String> valores, String nombre, List<String> sinLeer) {
        List<Map.Entry<String, Double>> orden = marcas.entrySet().stream().filter(e -> e.getKey().startsWith(grupo))
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed()).toList();
        if (orden.isEmpty() || orden.get(0).getValue() < 0.045) return null;
        if (orden.size() > 1 && orden.get(1).getValue() > orden.get(0).getValue() * 0.6) {
            sinLeer.add(nombre);
            return null;
        }
        return valores.get(orden.get(0).getKey().substring(grupo.length()));
    }

    /** De las dos lecturas de una casilla, la que sirve. En un número suele perderse un dígito, no aparecer uno de más: gana el más largo. */
    private static String mejor(String campo, String a, String b) {
        if (a == null || a.isBlank()) return b;
        if (b == null || b.isBlank()) return a;
        if (campo.matches("descripcionPeticion|observaciones")) return enPalabras(b) > enPalabras(a) ? b : a;
        return campo.endsWith("Documento") && b.length() > a.length() || !campo.matches(".*(Documento|Telefono|Celular)")
                && letras(b) > letras(a) * 1.3 ? b : a;
    }

    private static String primero(Map<String, List<String>> escrito, String campo) {
        return escrito.getOrDefault(campo, List.of()).stream().filter(t -> !digitos(t).isEmpty()).findFirst().orElse(null);
    }

    /** Cuántas letras hacen parte de palabras que parecen de verdad: solo letras, con alguna vocal y consonante. */
    private static long enPalabras(String t) {
        return java.util.regex.Pattern.compile("(?<!\\S)[(«\"¿¡]?(\\p{L}{3,})[)».,;:\"?!]*(?!\\S)").matcher(t).results().map(m -> Palabra.sinTildes(m.group(1)))
                .filter(p -> p.matches("(?=.*[aeiou])(?=.*[^aeiou]).*") && !p.matches(".*[^aeiou\\s]{4}.*")).mapToLong(String::length).sum();
    }

    private static long letras(String t) {
        return t.chars().filter(Character::isLetterOrDigit).count();
    }

    private static String valor(String campo, String t) {
        if (campo.endsWith("Documento")) {
            String n = digitos(t);
            return n.length() >= 5 && n.length() <= 12 ? n : null;
        }
        if (campo.endsWith("Telefono") || campo.equals("respCelular")) return FormularioPqrsf.telefono(digitos(t));
        if (campo.equals("pacEmail") || campo.equals("respCorreo")) {
            String correo = t.replaceAll("\\s+", "").replace(",", ".").toLowerCase();
            return correo.matches("[a-z0-9][a-z0-9._+-]*[a-z0-9]@[a-z0-9][a-z0-9-]*(\\.[a-z]{2,})+") ? correo : null;
        }
        String plano = Palabra.sinTildes(t);
        if (campo.equals("pacRegimen")) {
            return plano.matches(".*(contri|ribut).*") ? "Régimen Contributivo" : plano.matches(".*(subs|sidia).*") ? "Régimen Subsidiado"
                    : plano.contains("espec") ? "Especial" : plano.matches(".*(partic|cular).*") ? "Particular" : null;
        }
        if (campo.equals("pacEntidad")) {
            // «E PS», «EP S»: la sigla se parte con facilidad
            String conocida = InterpretePqrsf.entidad(plano.replaceAll("(?i)\\be ?p ?s\\b", "eps"));
            if (conocida != null) return conocida;
        }
        if (campo.matches(".*(Nombre|Apellido)$")) {
            String nombre = FormularioPqrsf.nombre(t.replaceAll("[^\\p{L} ]", " ").replaceAll("(?<!\\p{L})\\p{L}(?!\\p{L})", " ").replaceAll("\\s+", " ").trim());
            return nombre == null || !nombre.matches(".*\\p{L}{3}.*") ? null : nombre;
        }
        String limpio = t.replaceAll("(?m)^[\\s_|.,:;'\\-–—~]+|[\\s_|:;'\\-–—~]+$", "").trim();
        // «ralle 10», «naile 10»: la primera palabra de una dirección casi siempre es «Calle»
        if (campo.endsWith("Direccion")) limpio = limpio.replaceFirst("(?i)^\\p{L}{0,2}a[li1]{1,2}[lie]{0,2}e?(?=\\s*\\d)", "Calle");
        if (campo.matches("descripcionPeticion|observaciones") && enPalabras(limpio) < letras(limpio) * 0.4) return null; // garabatos
        if (campo.endsWith("Direccion") && enPalabras(limpio) < 3) return null;
        return letras(limpio) < 3 ? null : limpio;
    }

    /** En una casilla de números, lo que parece letra es un número mal leído. */
    private static String digitos(String t) {
        return t.replaceAll("[OoQD]", "0").replaceAll("[lI|i!]", "1").replaceAll("[Zz]", "2").replaceAll("[Ss]", "5").replace('B', '8').replaceAll("\\D", "");
    }

    private static String fecha(String dia, String mes, String anio) {
        if (dia == null || mes == null || anio == null) return null;
        try {
            LocalDate f = LocalDate.of(Integer.parseInt(digitos(anio)), Integer.parseInt(digitos(mes)), Integer.parseInt(digitos(dia)));
            return f.isAfter(LocalDate.now()) || f.isBefore(LocalDate.now().minusYears(1)) ? null : f.toString();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** La casilla ampliada y con margen: la letra pequeña y pegada al borde casi no se reconoce. */
    private static BufferedImage recorte(BufferedImage im, int x0, int y0, int x1, int y1, double aumento) {
        int w = x1 - x0;
        int h = y1 - y0;
        BufferedImage r = new BufferedImage((int) (w * aumento) + 80, (int) (h * aumento) + 80, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = r.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, r.getWidth(), r.getHeight());
        g.drawImage(im, 40, 40, 40 + (int) (w * aumento), 40 + (int) (h * aumento), x0, y0, x1, y1, null);
        g.dispose();
        return r;
    }

    // ------------------------------------------------------------ Ubicación

    /** De la plantilla a la hoja leída. Null si no se reconocen suficientes palabras impresas en su lugar. */
    private static double[][] ajustar(List<Punto> leidas) {
        Map<String, List<Punto>> plantilla = IMPRESAS.stream().collect(Collectors.groupingBy(Punto::clave));
        Map<String, List<Punto>> hoja = leidas.stream().collect(Collectors.groupingBy(Punto::clave));
        List<Punto[]> pares = new ArrayList<>();
        plantilla.forEach((clave, p) -> {
            if (p.size() == 1 && hoja.getOrDefault(clave, List.of()).size() == 1) pares.add(new Punto[]{p.get(0), hoja.get(clave).get(0)});
        });
        double[][] a = null;
        for (int vuelta = 0; vuelta < 8; vuelta++) {
            if (pares.size() < 12) return null;
            a = resolver(pares, 3);
            if (a == null) return null;
            double[][] actual = a;
            double medio = pares.stream().mapToDouble(p -> error(actual, p)).sorted().skip(pares.size() / 2).findFirst().orElse(0);
            pares.removeIf(p -> error(actual, p) > Math.max(3, medio * 3));
        }
        // Con la hoja ya ubicada también sirven las palabras repetidas, y se corrige la perspectiva de una foto
        for (int vuelta = 0; vuelta < 3; vuelta++) {
            pares.clear();
            for (Punto p : IMPRESAS) {
                double[] lugar = mover(a, p.x(), p.y());
                hoja.getOrDefault(p.clave(), List.of()).stream().min(java.util.Comparator.comparingDouble(o -> Math.hypot(o.x() - lugar[0], o.y() - lugar[1])))
                        .filter(o -> Math.hypot(o.x() - lugar[0], o.y() - lugar[1]) < 5).ifPresent(o -> pares.add(new Punto[]{p, o}));
            }
            if (pares.size() < MIN_PALABRAS) return null;
            double[][] mejor = resolver(pares, pares.size() > 60 ? 6 : 3);
            if (mejor == null) return null;
            a = mejor;
        }
        double[][] fin = a;
        double error = pares.stream().mapToDouble(p -> error(fin, p)).average().orElse(99);
        return error > 1.6 ? null : a;
    }

    private static double error(double[][] a, Punto[] par) {
        double[] m = mover(a, par[0].x(), par[0].y());
        return Math.hypot(m[0] - par[1].x(), m[1] - par[1].y());
    }

    private static double[] base(double x, double y) {
        double u = x / 306 - 1;
        double v = y / 396 - 1;
        return new double[]{1, u, v, u * v, u * u, v * v};
    }

    private static double[] mover(double[][] a, double x, double y) {
        double[] b = base(x, y);
        double[] r = new double[2];
        for (int e = 0; e < 2; e++) for (int i = 0; i < a[e].length; i++) r[e] += a[e][i] * b[i];
        return r;
    }

    /** Mínimos cuadrados con {@code n} términos. */
    private static double[][] resolver(List<Punto[]> pares, int n) {
        double[][] m = new double[n][n + 2];
        for (Punto[] p : pares) {
            double[] b = base(p[0].x(), p[0].y());
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < n; j++) m[i][j] += b[i] * b[j];
                m[i][n] += b[i] * p[1].x();
                m[i][n + 1] += b[i] * p[1].y();
            }
        }
        for (int c = 0; c < n; c++) {
            int mayor = c;
            for (int f = c + 1; f < n; f++) if (Math.abs(m[f][c]) > Math.abs(m[mayor][c])) mayor = f;
            double[] t = m[c];
            m[c] = m[mayor];
            m[mayor] = t;
            if (Math.abs(m[c][c]) < 1e-6) return null;
            for (int f = 0; f < n; f++) {
                if (f == c) continue;
                double k = m[f][c] / m[c][c];
                for (int j = c; j < n + 2; j++) m[f][j] -= k * m[c][j];
            }
        }
        double[][] r = new double[2][n];
        for (int i = 0; i < n; i++) {
            r[0][i] = m[i][n] / m[i][i];
            r[1][i] = m[i][n + 1] / m[i][i];
        }
        return r;
    }
}
