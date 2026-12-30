package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.model.NombrePersona;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Saca los datos del formato PSIAU-FO-05 (o de una carta con «Etiqueta: valor») a partir de las palabras de un documento.
 * Solo devuelve lo que encontró: nunca completa ni adivina un dato. Las claves son los campos de PqrsfRequestDTO.
 */
final class FormularioPqrsf {

    /** Etiquetas del formato y de las variantes más comunes. Se busca primero la más larga. */
    private enum Etiqueta {
        FAMILIAR("datos personales del familiar", "datos del familiar", "datos del acompanante"),
        PACIENTE("datos del paciente", "datos personales del paciente"),
        PRIMER_APELLIDO("primer apellido"), SEGUNDO_APELLIDO("segundo apellido"),
        PRIMER_NOMBRE("primer nombre"), SEGUNDO_NOMBRE("segundo nombre"),
        TIPO_DOCUMENTO("tipo de documento td", "tipo de documento"),
        NUMERO_DOCUMENTO("n td", "no td", "notd", "ntd", "nro td", "numero td", "numero de documento", "n de documento", "no de documento",
                "numero de identificacion", "documento de identidad"),
        DIRECCION("direccion domicilio", "direccion de domicilio", "direccion de residencia", "direccion"),
        TELEFONO("telefono de contacto", "telefono"),
        CORREO("email", "correo electronico"),
        REGIMEN("regimen de afiliacion al sgsss", "regimen de afiliacion"),
        ENTIDAD("entidad"),
        POBLACION("tipo de poblacion"),
        TIPO("seleccione", "tipo de solicitud"),
        DESCRIPCION("descripcion de la peticion queja reclamo sugerencia o felicitacion"),
        MEDIO("forma en la que desea recibir la respuesta a su peticion", "forma en la que desea recibir la respuesta"),
        RESP_DIRECCION("direccion completa"), RESP_BARRIO("barrio y o vereda", "barrio yo vereda", "barrio"), RESP_MUNICIPIO("municipio"),
        RESP_CELULAR("n celular", "no celular", "numero celular", "celular"), RESP_CORREO("direccion correo", "direccion de correo"),
        OPCION_CORREO("c correo electronico"),
        OBSERVACIONES("observaciones"), FIRMA("firma"), CC("cc"),
        FECHA("fecha de recepcion"), RADICADO("n de radicado", "no de radicado"),
        // Textos fijos que nunca son un valor
        MARQUE("marque con una x una unica opcion"), DATOS_BASICOS("1 datos basicos", "datos basicos");

        final List<String[]> frases;

        Etiqueta(String... frases) {
            this.frases = Arrays.stream(frases).map(f -> f.split(" ")).toList();
        }
    }

    private record Marca(Etiqueta etiqueta, List<Palabra> palabras) {
        double x0() { return palabras.get(0).x0(); }
        double x1() { return palabras.stream().mapToDouble(Palabra::x1).max().orElse(0); }
        double y() { return palabras.get(0).y(); }
        double centro() { return (x0() + x1()) / 2; }
    }

    /** Opción de una lista: valor que guarda el sistema y las formas en que puede venir escrita. */
    private record Opcion(String valor, String... formas) {}

    private static final List<Opcion> DOCUMENTOS = List.of(
            new Opcion("Cedula Ciudadanía", "cedula ciudadania", "cedula de ciudadania", "cc"),
            new Opcion("Tarjeta de Identidad", "tarjeta identidad", "tarjeta de identidad", "ti"),
            new Opcion("Registro Civil", "registro civil", "rc"),
            new Opcion("Cédula de Extranjería", "cedula extranjeria", "cedula de extranjeria", "ce"),
            new Opcion("Pasaporte", "pasaporte"),
            new Opcion("Número único de identificación personal", "n unico de id personal", "numero unico de identificacion personal", "nuip"),
            new Opcion("Adulto sin identificación", "adulto sin identificacion"),
            new Opcion("Menor sin identificación", "menor sin identificacion"),
            new Opcion("Carnet diplomático", "carnet diplomatico"),
            new Opcion("Certificado nacido vivo", "certificado nacido vivo"),
            new Opcion("Salvoconducto", "salvoconducto"),
            new Opcion("Permiso especial de permanencia", "per especial de permanencia", "permiso especial de permanencia"),
            new Opcion("Permiso por protección personal", "permiso por proteccion personal"));

    private static final List<Opcion> POBLACIONES = List.of(
            new Opcion("Adulto Mayor", "adulto mayor"), new Opcion("Desmovilizado", "desmovilizado"),
            new Opcion("LGBTIQ+", "lgbtiq", "lgbti"),
            new Opcion("Usuario con debilidad manifiesta", "usuario con debilidad manifiesta"),
            new Opcion("Afrodescendientes", "afrodescendientes"), new Opcion("Indígenas", "indigenas"),
            new Opcion("Mujer gestante", "mujer gestante"), new Opcion("Niños(as)", "ninosas", "ninos"),
            new Opcion("Veterano de la fuerza pública", "veterano de la fuerza publica"),
            new Opcion("Movilidad reducida", "movilidad reducida"), new Opcion("Lactantes", "lactantes"),
            new Opcion("Desplazados", "desplazados"), new Opcion("Adolescentes", "adolescentes"),
            new Opcion("Víctimas", "victimas"), new Opcion("Etnia", "etnia"), new Opcion("Ninguno", "ninguno"));

    private static final List<Opcion> TIPOS = List.of(
            new Opcion("(P) Petición", "peticion"), new Opcion("(Q) Queja", "queja"), new Opcion("(R) Reclamo", "reclamo"),
            new Opcion("(S) Sugerencia", "sugerencia"), new Opcion("(F) Felicitación", "felicitacion"));

    private static final List<Opcion> MEDIOS = List.of(
            new Opcion("A", "a domicilio"), new Opcion("B", "b personalmente"), new Opcion("C", "c correo electronico"));

    /** Todas las listas que se marcan con una X. */
    private static final List<Opcion> TODAS = java.util.stream.Stream.of(DOCUMENTOS, POBLACIONES, TIPOS, MEDIOS).flatMap(List::stream).toList();

    private static final List<Opcion> REGIMENES = List.of(
            new Opcion("Régimen Contributivo", "contributivo"), new Opcion("Régimen Subsidiado", "subsidiado"),
            new Opcion("Especial", "especial"), new Opcion("Particular", "particular"));

    private static final Pattern MARCADA = Pattern.compile("[xX☒☑✓✔✗✘]|[(\\[_|]+[xX][)\\]_|]+");
    private static final Pattern VACIA = Pattern.compile("[☐□()\\[\\]]|\\(\\)|\\[]|_{1,3}|\\|_\\|");

    private final List<List<Palabra>> renglones;
    private final List<Marca> marcas = new ArrayList<>();
    /** Palabras que hacen parte de una etiqueta (o son relleno): no pueden ser un valor. */
    private final Set<Palabra> fijas = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final Map<String, String> datos = new LinkedHashMap<>();

    private FormularioPqrsf(List<Palabra> palabras) {
        renglones = renglones(palabras);
        buscarEtiquetas();
    }

    /** Datos del formato PSIAU-FO-05, o un mapa vacío si el documento no es ese formato. */
    static Map<String, String> leerFormato(List<Palabra> palabras) {
        FormularioPqrsf f = new FormularioPqrsf(palabras);
        return f.esFormato() ? f.extraer() : Map.of();
    }

    /** Se reconoce por sus etiquetas, para aceptar también copias sin el código. */
    private boolean esFormato() {
        Set<Etiqueta> clave = marcas.stream().map(Marca::etiqueta).collect(Collectors.toSet());
        clave.retainAll(Set.of(Etiqueta.PRIMER_APELLIDO, Etiqueta.PRIMER_NOMBRE, Etiqueta.PACIENTE, Etiqueta.REGIMEN,
                Etiqueta.POBLACION, Etiqueta.DESCRIPCION, Etiqueta.MEDIO));
        return clave.size() >= 4;
    }

    // =====================================================================
    // FORMATO
    // =====================================================================

    private Map<String, String> extraer() {
        Marca familiar = primera(Etiqueta.FAMILIAR, 0);
        Marca paciente = primera(Etiqueta.PACIENTE, 0);
        double inicioPaciente = paciente != null ? paciente.y() : 0;
        double finPaciente = yDe(Etiqueta.DESCRIPCION, inicioPaciente, Double.MAX_VALUE);
        if (familiar != null && familiar.y() < inicioPaciente) persona("fam", familiar.y(), inicioPaciente);
        persona("pac", inicioPaciente, finPaciente);

        poner("pacEmail", correo(valorDe(Etiqueta.CORREO, inicioPaciente, finPaciente)));
        poner("pacRegimen", unica(REGIMENES, valorDe(Etiqueta.REGIMEN, inicioPaciente, finPaciente)));
        poner("pacEntidad", valorDe(Etiqueta.ENTIDAD, inicioPaciente, finPaciente));
        double yPoblacion = yDe(Etiqueta.POBLACION, inicioPaciente, inicioPaciente);
        double yTipo = yDe(Etiqueta.TIPO, yPoblacion, finPaciente);
        poner("pacPoblacion", marcada(POBLACIONES, yPoblacion - 14, yTipo));
        poner("pacPoblacion", unica(POBLACIONES, valorDe(Etiqueta.POBLACION, inicioPaciente, finPaciente)));
        poner("tipoPeticion", marcada(TIPOS, yTipo - 14, finPaciente));
        poner("tipoPeticion", unica(TIPOS, valorDe(Etiqueta.TIPO, inicioPaciente, finPaciente)));

        Marca descripcion = primera(Etiqueta.DESCRIPCION, 0);
        double yMedio = yDe(Etiqueta.MEDIO, finPaciente, Double.MAX_VALUE);
        double yObservaciones = yDe(Etiqueta.OBSERVACIONES, finPaciente, Double.MAX_VALUE);
        double yFirma = yDe(Etiqueta.FIRMA, finPaciente, Double.MAX_VALUE);
        if (descripcion != null) poner("descripcionPeticion", textoEntre(descripcion, Math.min(yMedio, yObservaciones)));

        if (yMedio < Double.MAX_VALUE) {
            double fin = yObservaciones > yMedio ? yObservaciones : yFirma;
            poner("medioRespuesta", marcada(MEDIOS, yMedio, fin));
            poner("respDireccion", valorDe(Etiqueta.RESP_DIRECCION, yMedio, fin));
            poner("respBarrio", valorDe(Etiqueta.RESP_BARRIO, yMedio, fin));
            poner("respMunicipio", valorDe(Etiqueta.RESP_MUNICIPIO, yMedio, fin));
            poner("respTelefono", telefono(valorDe(Etiqueta.TELEFONO, yMedio, fin)));
            poner("respCelular", telefono(valorDe(Etiqueta.RESP_CELULAR, yMedio, fin)));
            poner("respCorreo", correo(valorDe(Etiqueta.RESP_CORREO, yMedio, fin)));
        }
        Marca observaciones = primera(Etiqueta.OBSERVACIONES, finPaciente);
        if (observaciones != null && yFirma > observaciones.y()) poner("observaciones", textoEntre(observaciones, yFirma));
        poner("firmaDocumento", documento(valorDe(Etiqueta.CC, yFirma - 20, Double.MAX_VALUE)));
        return datos;
    }

    private void persona(String quien, double desde, double hasta) {
        Etiqueta[] nombres = {Etiqueta.PRIMER_APELLIDO, Etiqueta.SEGUNDO_APELLIDO, Etiqueta.PRIMER_NOMBRE, Etiqueta.SEGUNDO_NOMBRE};
        String[] campos = {"PrimerApellido", "SegundoApellido", "PrimerNombre", "SegundoNombre"};
        List<Marca> fila = Arrays.stream(nombres).map(e -> entre(e, desde, hasta)).filter(m -> m != null).toList();
        // Al lado de la etiqueta si alguno viene así; si no, en la casilla de abajo (como en el formato impreso)
        boolean alLado = fila.stream().anyMatch(m -> !aLaDerecha(m).isBlank());
        Map<Etiqueta, String> debajo = alLado ? Map.of() : debajoDe(fila);
        for (int i = 0; i < nombres.length; i++) {
            Marca m = entre(nombres[i], desde, hasta);
            if (m != null) poner(quien + campos[i], nombre(alLado ? aLaDerecha(m) : debajo.get(nombres[i])));
        }

        double yTipo = yDe(Etiqueta.TIPO_DOCUMENTO, desde, hasta);
        if (yTipo < hasta) {
            double fin = Math.min(hasta, yDe(Etiqueta.DIRECCION, yTipo, yTipo + 80));
            poner(quien + "TipoDocumento", marcada(DOCUMENTOS, yTipo - 14, fin));
            poner(quien + "TipoDocumento", unica(DOCUMENTOS, valorDe(Etiqueta.TIPO_DOCUMENTO, desde, hasta)));
        }
        poner(quien + "NumeroDocumento", documento(valorDe(Etiqueta.NUMERO_DOCUMENTO, desde, hasta)));
        poner(quien + "NumeroDocumento", documentoSuelto(yTipo - 14, Math.min(hasta, yDe(Etiqueta.DIRECCION, yTipo, yTipo + 80)) - 3));
        poner(quien + "Direccion", valorDe(Etiqueta.DIRECCION, desde, hasta));
        poner(quien + "Telefono", telefono(valorDe(Etiqueta.TELEFONO, desde, hasta)));
        poner(quien + "Telefono", telefono(valorDe(Etiqueta.RESP_CELULAR, desde, hasta)));
    }

    /** En un escaneado la etiqueta «N° T.D» puede no leerse: sirve el único número que haya entre las casillas del tipo de documento. */
    private String documentoSuelto(double desde, double hasta) {
        List<String> numeros = renglones.stream().flatMap(List::stream).filter(p -> p.y() >= desde && p.y() < hasta && p.texto().matches("[\\d.,]{6,14}"))
                .map(p -> documento(p.texto())).filter(n -> n != null && n.length() >= 6).distinct().toList();
        return numeros.size() == 1 ? numeros.get(0) : null;
    }

    private void poner(String campo, String valor) {
        if (valor != null && !valor.isBlank()) datos.putIfAbsent(campo, valor.trim());
    }

    // ------------------------------------------------------------ Posiciones

    /** Palabras agrupadas por renglón, de arriba abajo y de izquierda a derecha. */
    private static List<List<Palabra>> renglones(List<Palabra> palabras) {
        List<List<Palabra>> lista = new ArrayList<>();
        double y = 0;
        for (Palabra p : palabras.stream().sorted(Comparator.comparingDouble(Palabra::y)).toList()) {
            if (lista.isEmpty() || p.y() - y > p.alto() * 0.45) {
                lista.add(new ArrayList<>());
                y = p.y();
            }
            lista.get(lista.size() - 1).add(p);
        }
        lista.forEach(r -> r.sort(Comparator.comparingDouble(Palabra::x0)));
        return lista;
    }

    private void buscarEtiquetas() {
        record Frase(Etiqueta etiqueta, String[] palabras) {}
        List<Frase> frases = new ArrayList<>();
        for (Etiqueta e : Etiqueta.values()) e.frases.forEach(f -> frases.add(new Frase(e, f)));
        frases.sort(Comparator.comparingInt(f -> -f.palabras().length));

        // Etiquetas que en su celda de Word ocupan más de un renglón
        Map<Integer, List<Palabra>> porCelda = new LinkedHashMap<>();
        for (List<Palabra> r : renglones) {
            for (Palabra p : r) if (p.celda() >= 0 && !p.clave().isEmpty()) porCelda.computeIfAbsent(p.celda(), k -> new ArrayList<>()).add(p);
        }
        for (List<Palabra> c : porCelda.values()) {
            for (Frase f : frases) {
                for (int i = 0; i + f.palabras().length <= c.size(); i++) {
                    List<Palabra> tramo = c.subList(i, i + f.palabras().length);
                    if (tramo.get(0).y() < tramo.get(tramo.size() - 1).y() && tramo.stream().noneMatch(fijas::contains) && mismas(tramo, f.palabras())) {
                        marcas.add(new Marca(f.etiqueta(), List.copyOf(tramo)));
                        fijas.addAll(tramo);
                    }
                }
            }
        }

        // Lo que la persona escribió en la descripción y en las observaciones no son etiquetas
        boolean textoLibre = false;
        for (List<Palabra> renglon : renglones) {
            List<Palabra> r = renglon.stream().filter(p -> !p.clave().isEmpty()).toList();
            List<Marca> delRenglon = new ArrayList<>();
            for (Frase f : frases) {
                for (int i = 0; i + f.palabras().length <= r.size(); i++) {
                    List<Palabra> tramo = r.subList(i, i + f.palabras().length);
                    if (tramo.stream().noneMatch(fijas::contains) && coincide(tramo, f.palabras()) && empieza(renglon, tramo)) {
                        delRenglon.add(new Marca(f.etiqueta(), List.copyOf(tramo)));
                        fijas.addAll(tramo);
                    }
                }
            }
            if (textoLibre) {
                // Solo termina el texto libre una etiqueta que empieza el renglón
                boolean termina = delRenglon.stream().anyMatch(m -> m.palabras().get(0) == r.get(0)
                        && Set.of(Etiqueta.MEDIO, Etiqueta.OBSERVACIONES, Etiqueta.FIRMA).contains(m.etiqueta()));
                if (!termina) {
                    renglon.forEach(fijas::remove);
                    continue;
                }
                textoLibre = false;
            }
            marcas.addAll(delRenglon);
            if (delRenglon.stream().anyMatch(m -> m.etiqueta() == Etiqueta.DESCRIPCION || m.etiqueta() == Etiqueta.OBSERVACIONES)) textoLibre = true;
        }
    }

    /** Una etiqueta de una sola palabra debe ir al comienzo o llevar dos puntos: en «Calle 5 barrio Sur», «barrio» es parte del valor. */
    private static boolean empieza(List<Palabra> renglon, List<Palabra> tramo) {
        Palabra p = tramo.get(0);
        int i = renglon.indexOf(p);
        if (tramo.size() > 1 || i == 0 || p.texto().endsWith(":")) return true;
        Palabra previa = renglon.get(i - 1);
        return previa.celda() != p.celda() || p.x0() - previa.x1() > p.alto() * 0.9 || previa.clave().isEmpty();
    }

    private static boolean mismas(List<Palabra> tramo, String[] frase) {
        for (int i = 0; i < frase.length; i++) if (!tramo.get(i).clave().equals(frase[i])) return false;
        return true;
    }

    private static boolean coincide(List<Palabra> tramo, String[] frase) {
        if (!mismas(tramo, frase)) return false;
        for (int i = 0; i < frase.length; i++) {
            // Seguidas de verdad: «Dirección» de una columna y «Completa» de otra no forman una etiqueta
            if (i > 0 && tramo.get(i).x0() - tramo.get(i - 1).x1() > tramo.get(i).alto() * 1.6) return false;
        }
        return true;
    }

    private Marca primera(Etiqueta e, double desde) {
        return entre(e, desde, Double.MAX_VALUE);
    }

    private Marca entre(Etiqueta e, double desde, double hasta) {
        return marcas.stream().filter(m -> m.etiqueta() == e && m.y() >= desde && m.y() < hasta).min(Comparator.comparingDouble(Marca::y)).orElse(null);
    }

    private double yDe(Etiqueta e, double desde, double siNoEsta) {
        Marca m = primera(e, desde);
        return m == null ? siNoEsta : m.y();
    }

    // --------------------------------------------------------------- Valores

    private String valorDe(Etiqueta e, double desde, double hasta) {
        Marca m = entre(e, desde, hasta);
        if (m == null) return "";
        String valor = aLaDerecha(m);
        return valor.isBlank() ? debajoDe(List.of(m)).getOrDefault(e, "") : valor;
    }

    /** Valor escrito a la derecha de la etiqueta, hasta la etiqueta siguiente; incluye los renglones en que se partió. */
    private String aLaDerecha(Marca m) {
        double limite = marcas.stream().filter(o -> o != m && Math.abs(o.y() - m.y()) < 7 && o.x0() >= m.x1())
                .mapToDouble(Marca::x0).min().orElse(Double.MAX_VALUE);
        Predicate<Palabra> enColumna = p -> esValor(p) && p.x0() >= m.x1() - 1 && p.x0() < limite;

        // Renglones a la altura de la etiqueta (un valor de dos renglones queda centrado: uno un poco arriba y otro abajo)
        List<Palabra> valor = new ArrayList<>();
        for (List<Palabra> r : renglones) {
            for (Palabra p : r) if (Math.abs(p.y() - m.y()) <= p.alto() * 0.8 && enColumna.test(p)) valor.add(p);
        }
        if (valor.isEmpty()) return "";
        crecer(valor, enColumna, m.y());
        return unir(valor);
    }

    /** Agrega los renglones pegados arriba o abajo del valor que son su continuación. */
    private void crecer(List<Palabra> valor, Predicate<Palabra> enColumna, double yEtiqueta) {
        Set<Integer> celdas = valor.stream().map(Palabra::celda).collect(Collectors.toCollection(HashSet::new));
        boolean conCeldas = !celdas.contains(-1);
        double alto = valor.get(0).alto();
        for (boolean crecio = true; crecio; ) {
            crecio = false;
            double arriba = valor.stream().mapToDouble(Palabra::y).min().orElse(0);
            double abajo = valor.stream().mapToDouble(Palabra::y).max().orElse(0);
            for (List<Palabra> r : renglones) {
                double y = r.get(0).y();
                if (y >= arriba - 0.5 && y <= abajo + 0.5) continue;
                if (y < arriba - alto * 1.45 || y > abajo + alto * 1.45 || y < yEtiqueta - alto * 1.6) continue;
                // En un PDF no hay celdas: un renglón con etiquetas ya es otra fila
                if (!conCeldas && marcas.stream().anyMatch(o -> Math.abs(o.y() - y) < alto * 0.45 && o.y() != yEtiqueta)) continue;
                List<Palabra> mas = r.stream().filter(enColumna).filter(p -> !conCeldas || celdas.contains(p.celda()))
                        .filter(p -> valor.stream().noneMatch(v -> v == p)).toList();
                if (mas.isEmpty()) continue;
                valor.addAll(mas);
                crecio = true;
                break;
            }
        }
    }

    /** Valores escritos debajo de una fila de etiquetas: cada grupo de palabras va con la etiqueta más cercana. */
    private Map<Etiqueta, String> debajoDe(List<Marca> fila) {
        Map<Etiqueta, List<Palabra>> porEtiqueta = new LinkedHashMap<>();
        if (fila.isEmpty()) return Map.of();
        double y = fila.stream().mapToDouble(Marca::y).max().orElse(0);
        double hasta = marcas.stream().filter(m -> !fila.contains(m)).mapToDouble(Marca::y).filter(v -> v > y + 3).min().orElse(y + 60);
        double izquierda = fila.stream().mapToDouble(Marca::x0).min().orElse(0);
        double derecha = marcas.stream().filter(o -> !fila.contains(o) && Math.abs(o.y() - y) < 7 && o.x0() > izquierda)
                .mapToDouble(Marca::x0).min().orElse(Double.MAX_VALUE);
        // Una sola etiqueta: solo lo que está justo debajo, para no tomar lo de otra columna
        double x = fila.size() == 1 ? izquierda - 6 : 0;

        for (List<Palabra> r : renglones) {
            if (r.get(0).y() <= y + 3 || r.get(0).y() >= Math.min(hasta, y + 60) - 3) continue;
            List<Palabra> grupo = new ArrayList<>();
            for (Palabra p : r) {
                if (!esValor(p) || p.x0() < x || p.x0() >= derecha) continue;
                Palabra previa = grupo.isEmpty() ? null : grupo.get(grupo.size() - 1);
                if (previa != null && (p.x0() - previa.x1() > p.alto() * 0.75 || p.celda() != previa.celda())) {
                    repartir(grupo, fila, porEtiqueta);
                    grupo = new ArrayList<>();
                }
                grupo.add(p);
            }
            repartir(grupo, fila, porEtiqueta);
        }
        return porEtiqueta.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> unir(e.getValue())));
    }

    private static void repartir(List<Palabra> grupo, List<Marca> fila, Map<Etiqueta, List<Palabra>> porEtiqueta) {
        if (grupo.isEmpty()) return;
        double x0 = grupo.get(0).x0();
        double centro = (x0 + grupo.get(grupo.size() - 1).x1()) / 2;
        fila.stream().min(Comparator.comparingDouble(m -> Math.min(Math.abs(m.x0() - x0), Math.abs(m.centro() - centro))))
                .ifPresent(m -> porEtiqueta.computeIfAbsent(m.etiqueta(), k -> new ArrayList<>()).addAll(grupo));
    }

    /** Texto libre entre una etiqueta y la altura {@code hasta}, conservando los renglones. */
    private String textoEntre(Marca desde, double hasta) {
        StringBuilder texto = new StringBuilder();
        double anterior = desde.y();
        for (List<Palabra> r : renglones) {
            if (r.get(0).y() < desde.y() - 3 || r.get(0).y() >= hasta - 8) continue;
            List<Palabra> valor = r.stream().filter(this::esValor)
                    .filter(p -> Math.abs(p.y() - desde.y()) > 4 || p.x0() >= desde.x1()).toList();
            if (valor.isEmpty() || valor.stream().allMatch(p -> p.clave().isEmpty() || p.clave().matches("\\d"))) continue;
            if (!texto.isEmpty()) texto.append(r.get(0).y() - anterior > r.get(0).alto() * 3 ? "\n\n" : "\n");
            texto.append(valor.stream().map(Palabra::texto).collect(Collectors.joining(" ")));
            anterior = r.get(0).y();
        }
        return texto.toString().trim();
    }

    private boolean esValor(Palabra p) {
        return !fijas.contains(p) && !p.texto().matches("[_.:\\-–—…|]+") && !VACIA.matcher(p.texto()).matches();
    }

    private static String unir(List<Palabra> palabras) {
        return palabras.stream().sorted(Comparator.<Palabra>comparingDouble(p -> Math.round(p.y() / 4)).thenComparingDouble(Palabra::x0))
                .map(p -> p.texto().replaceAll("^_+|_+$", "")).filter(t -> !t.isBlank())
                .collect(Collectors.joining(" ")).replaceAll("^[:\\s]+", "").trim();
    }

    // -------------------------------------------------------------- Casillas

    /** Opción marcada con una X entre dos alturas; null si no hay ninguna o no es claro cuál es. */
    private String marcada(List<Opcion> opciones, double desde, double hasta) {
        Set<String> elegidas = new HashSet<>();
        for (List<Palabra> r : renglones) {
            for (Palabra x : r) {
                if (x.y() < desde || x.y() >= hasta || fijas.contains(x) || !MARCADA.matcher(x.texto()).matches()) continue;
                // Compite contra las opciones de todas las listas: la X de la lista vecina no es de esta
                Opcion elegida = opcionDe(x, casillaAntes(r));
                if (elegida != null && opciones.contains(elegida)) elegidas.add(elegida.valor());
            }
        }
        return elegidas.size() == 1 ? elegidas.iterator().next() : null;
    }

    /** ¿En este renglón la casilla va antes del texto («☒ Queja ☐ Reclamo»)? En el formato va después («Queja [X]»). */
    private static boolean casillaAntes(List<Palabra> renglon) {
        Set<String> inicios = TODAS.stream().flatMap(o -> Arrays.stream(o.formas())).map(f -> f.split(" ")[0]).collect(Collectors.toSet());
        for (Palabra p : renglon) {
            if (MARCADA.matcher(p.texto()).matches() || VACIA.matcher(p.texto()).matches()) return true;
            if (inicios.contains(p.clave())) return false;
        }
        return false;
    }

    private Opcion opcionDe(Palabra x, boolean antes) {
        Opcion mejor = null;
        double menor = Double.MAX_VALUE;
        for (Opcion o : TODAS) {
            for (String forma : o.formas()) {
                double distancia = distancia(x, forma.split(" "), antes);
                if (distancia < menor) {
                    menor = distancia;
                    mejor = o;
                }
            }
        }
        return mejor;
    }

    /** Qué tan lejos está de la X el texto completo de una opción (infinito si no está de ese lado). */
    private double distancia(Palabra x, String[] forma, boolean antes) {
        double lejos = 0;
        double alturas = 0;
        for (String palabra : forma) {
            Palabra cerca = null;
            double menor = Double.MAX_VALUE;
            for (List<Palabra> r : renglones) {
                if (Math.abs(r.get(0).y() - x.y()) > 13) continue;
                for (Palabra p : r) {
                    if (!p.clave().equals(palabra)) continue;
                    double dx = antes ? p.x0() - x.x1() : x.x0() - p.x1();
                    double total = dx + 4 * Math.abs(p.y() - x.y());
                    if (dx >= -2 && dx < 200 && total < menor) {
                        menor = total;
                        cerca = p;
                    }
                }
            }
            if (cerca == null) return Double.MAX_VALUE;
            lejos = Math.max(lejos, antes ? cerca.x1() - x.x1() : x.x0() - cerca.x0());
            alturas += Math.abs(cerca.y() - x.y());
        }
        return lejos + 4 * alturas / forma.length;
    }

    /** La única opción que menciona el texto; null si no menciona ninguna o menciona varias (la lista sin marcar). */
    private static String unica(List<Opcion> opciones, String texto) {
        if (texto == null) return null;
        String t = " " + Arrays.stream(texto.split("\\s+")).map(Palabra::clave).collect(Collectors.joining(" ")) + " ";
        List<String> halladas = opciones.stream()
                .filter(o -> Arrays.stream(o.formas()).anyMatch(f -> t.contains(" " + f + " "))).map(Opcion::valor).toList();
        return halladas.size() == 1 ? halladas.get(0) : null;
    }

    // =====================================================================
    // TEXTO LIBRE (CARTA O MENSAJE)
    // =====================================================================

    /** Número de documento: seguido o en grupos de tres con el mismo separador. En «27.123.123, 90 años» la edad no hace parte. */
    private static final String NUMERO = "(?:\\d(?<a>[., '])\\d{3}\\k<a>\\d{3}\\k<a>\\d{3}|\\d{1,3}(?<b>[., '])\\d{3}\\k<b>\\d{3}|\\d{1,3}[.,]\\d{3}|\\d[\\d.]{4,16}\\d)(?!\\d)";
    static final Pattern DOCUMENTO_LIBRE = Pattern.compile(
            "(?<![a-z])(cedula de extranjeria|cedula(?: de ciudadania)?|tarjeta de identidad|registro civil|pasaporte|permiso (?:especial de permanencia|por proteccion temporal)"
                    + "|documento(?: de identidad)?|identificad[oa] con(?: el)?|nuip|p\\.?p\\.?t|p\\.?e\\.?p|c\\.?\\s?c|t\\.?\\s?i|c\\.?\\s?e|r\\.?\\s?c)\\.?\\)?(?:\\s*\\((?:c\\.?\\s?c|t\\.?\\s?i|c\\.?\\s?e|r\\.?\\s?c|ppt|pep|nuip)\\.?\\))?"
                    + "(?:\\s*(?:de (?:ella|el)|del? (?:la |mi )?(?:paciente|usuari[oa]|mama|papa|hij[oa]|espos[oa])))?\\s*(?:es(?: el)?\\s*)?(?:numero|nro|no|n)?[\\s.:°º#]*(" + NUMERO + ")");

    /**
     * Formas de nombrar cada dato en una carta, una tabla o un mensaje (sin tildes). «pac» y «fam» cambian de persona: lo que
     * sigue es de ella. «dato» es un rótulo que no interesa, pero indica dónde termina el valor anterior.
     */
    private static final String[][] ROTULOS = {
            {"pac:Nombre", "(?:nombres?(?: completos?)?(?: y apellidos?)?)(?: completos?)?(?: del?(?: la| el)?)? (?:paciente|usuari[oa]|afiliad[oa]|afectad[oa]|beneficiari[oa])(?: afectad[oa])?"},
            {"pac:Nombre", "(?:paciente|usuari[oa]|afiliad[oa]|beneficiari[oa]|persona)(?: afectad[oa]| comun| afiliad[oa])?|afectad[oa]"},
            {"fam:Nombre", "(?:nombres?(?: completos?)?(?: y apellidos?)?)?(?: ?del?(?: la| el)?)? ?(?:familiar|acudiente|cuidador|cuidadora|acompanante|solicitante|peticionari[oa]|remitente|quejos[oa]|reclamante|quien (?:reporta|radica|solicita|interpone|presenta)(?: la \\w+| el \\w+)?)"},
            {"ApellidosNombres", "apellidos?(?: completos?)? y nombres?(?: completos?)?(?: del? (?:la |el )?(?:paciente|usuari[oa]))?"},
            {"Apellidos", "apellidos(?: completos)?(?: del? (?:la |el )?(?:paciente|usuari[oa]))?(?! y nombres?)"},
            {"Nombre", "(?:nombres?|apellidos?)(?: completos?)?(?: y (?:apellidos?|nombres?))?(?: completos?)?"},
            {"PrimerNombre", "primer nombre"}, {"SegundoNombre", "segundo nombre"},
            {"PrimerApellido", "primer apellido"}, {"SegundoApellido", "segundo apellido"},
            {"TipoDocumento", "tipo (?:de )?(?:documento|doc|identificacion|id)(?: de identidad)?"},
            {"NumeroDocumento", "(?:tipo (?:y|e|/|-) ?)?(?:(?:numero|nro|no|n)[.°º]* (?:de )?)?(?:documento|doc|identificacion|cedula)(?: de (?:identidad|identificacion|ciudadania))?(?: ?\\(?tipo y (?:numero|no|n)[.°º]*\\)?)?(?: del? (?:la |el )?(?:paciente|usuari[oa]|afiliad[oa]))?"},
            {"Telefono", "(?:(?:numeros?|nro|no)[.°º]* (?:de )?)?(?:telefonos?|celular(?:es)?|tel|cel|contacto|whatsapp)(?: (?:de )?(?:contacto|celular|fijo|movil))?(?: ?(?:/|y|o) ?(?:telefono|celular|fijo|movil|whatsapp|contacto)){0,2}(?: del? (?:la |el )?(?:paciente|usuari[oa]|afiliad[oa]))?"},
            {"Direccion", "direccion(?: (?:de |para )?(?:residencia|domicilio|vivienda|casa|notificacion(?:es)?|correspondencia|contacto|envio|respuesta))?(?: ?(?:/|y|o) ?(?:residencia|domicilio|notificacion(?:es)?|correspondencia))?(?: del? (?:la |el )?(?:paciente|usuari[oa]))?|dir|domicilio|residencia"},
            {"Email", "(?:direccion de )?(?:correo(?: electronico)?|e-?mail)(?: (?:de|para) (?:la |recibir (?:la )?)?(?:contacto|respuesta|notificacion(?:es)?|notificar))?(?: del? (?:la |el )?(?:paciente|usuari[oa]))?"},
            {"Entidad", "eps(?: o entidad| del? \\w+)?|e\\.p\\.s\\.?|eapb|entidad(?: de salud| aseguradora| eps| responsable)?|asegurador(?:a)?"},
            {"Regimen", "(?:tipo de )?regimen(?: de afiliacion)?(?: al sgsss)?|tipo de afiliacion"},
            {"Poblacion", "(?:tipo de )?poblacion(?: especial)?|grupo poblacional"},
            {"Tipo", "(?:tipo|clase)(?: de)? (?:solicitud|pqrs?f?d?|manifestacion|requerimiento)|clasificacion"},
            {"dato", "tipo de plan|plan|radicado(?: el| no| numero)?|fecha(?: de \\w+| nac\\w*)?|referencia(?: pqr anterior)?|edad|sexo|genero|ciudad|municipio|departamento|barrio|"
                    + "diagnostico|sede|area|servicio|motivo|asunto|descripcion|hechos|observaciones|reclamo|queja|peticion|requerimiento|cargo|firma|parentesco|estado civil|ocupacion"}
    };
    private static final Pattern ROTULO;
    private static final Pattern ROTULO_INICIAL;

    static {
        String todos = Arrays.stream(ROTULOS).map(r -> "(" + r[1] + ")").collect(Collectors.joining("|"));
        // Con dos puntos, en cualquier parte del renglón; sin ellos (una tabla), solo al comienzo
        ROTULO = Pattern.compile("(?<![a-z0-9])(?:" + todos + ")\\s*(?:\\([^)]{0,25}\\))?\\s*[:=]");
        ROTULO_INICIAL = Pattern.compile("^[\\s\\-•·>\\d.)]*(?:" + todos + ")(?![a-z0-9])[\\s.\\-–|]*");
    }
    private static final Pattern SECCION = Pattern.compile(
            "^\\W*(?:\\d\\W*)?(?:datos|informacion)(?: \\w+)? del? (?:la |el )?(?:(paciente|usuari[oa]|afiliad[oa]|afectad[oa]|caso)|(familiar|acudiente|cuidador|solicitante|peticionari[oa]|acompanante|quien \\w+))\\b.*");
    /** Título de sección sin la palabra «datos»: «Familiar o quien radica». */
    private static final Pattern SECCION_CORTA = Pattern.compile("^\\W*(?:(paciente|usuari[oa]|afectad[oa]|afiliad[oa])|(familiar|acudiente|cuidador[a]?|solicitante|peticionari[oa]|quien radica))"
            + "(?: (?:o|y|y/o) (?:quien \\w+|familiar|acudiente|cuidador[a]?|acompanante|solicitante|peticionari[oa]|afiliad[oa]))\\W*$");
    private static final Pattern SIN_DATO = Pattern.compile("(?:no (?:informad[oa]|informa|registra|aplica|tiene|reporta|refiere|disponible)|sin (?:informacion|datos?|registro)|n\\W?a|ningun[oa]?|desconocid[oa]|pendiente)\\W*");
    private static final Pattern CLASIFICADA = Pattern.compile("(?<![a-z])(peticion|queja|reclamo|sugerencia|felicitacion)\\s*[-–:]\\s*riesgo");
    /** Palabras que no hacen parte de un nombre: «Paciente refiere que…», «USUARIA EN SALA». */
    private static final Pattern NO_ES_NOMBRE = Pattern.compile("(?:^|.* )(?:que|no|si|en|con|por|para|se|su|es|al|un|una|y|o|refiere|manifiesta|solicita|indica|informa|presenta|sala|"
            + "comun|afectad[oa]|eps|ips|nombre|apellidos?|telefono|documento|identificacion|datos|registrad[oa]|plan|adulto|mayor|firma|area|responsable)(?: .*|$)");

    private static final Pattern REGIMEN_Y_EPS = Pattern.compile("(?i)^((?:r[eé]gimen )?(?:contributivo|subsidiado|especial))\\s*[-–—/,:|(]+\\s*(\\S.*?)\\)?$");
    /** Gmail corta los renglones a esta medida cuando manda el mensaje sin formato. */
    private static final int ANCHO_GMAIL = 72;

    /**
     * Une los renglones que el correo o la hoja cortaron por falta de espacio: «C.C. No.» y, abajo, «1.090.458.712». Se sabe que un
     * renglón se cortó porque la primera palabra del siguiente no cabía en él.
     */
    static String sinCortes(String texto) {
        String[] lineas = texto.replace("\r", "").split("\n", -1);
        // En una hoja, el ancho es el de sus renglones más largos (si varios llegan hasta ahí)
        int[] largos = Arrays.stream(lineas).mapToInt(l -> l.stripTrailing().length()).filter(n -> n > 0).sorted().toArray();
        int maximo = largos.length < 4 ? 0 : largos[largos.length - 1];
        boolean hoja = maximo >= 60 && maximo <= 130 && largos[largos.length - 3] > maximo * 0.9;
        StringBuilder unido = new StringBuilder();
        boolean viene = false; // este renglón es la continuación del anterior
        for (int i = 0; i < lineas.length; i++) {
            String l = lineas[i].stripTrailing();
            unido.append(viene ? l.stripLeading() : l);
            viene = false;
            if (i + 1 == lineas.length) break;
            String sigue = lineas[i + 1].trim();
            int conPalabra = l.length() + 1 + sigue.split("\\s", 2)[0].length();
            boolean cortado = !l.isBlank() && !sigue.isEmpty() && (l.length() <= 80 && conPalabra > ANCHO_GMAIL && l.length() > 40 || hoja && conPalabra > maximo);
            if (cortado) {
                String plana = Palabra.sinTildes(sigue.replaceAll("[*_]+", " ")).trim();
                Matcher r = ROTULO.matcher(plana);
                // Un punto final cierra la frase, salvo el de «No.» o «C.C.»
                String fin = Palabra.sinTildes(l);
                cortado = !(r.find() && r.start() == 0) && !plana.matches("^(?:[-•·>]|\\d{1,2}[.)] ).*") && !DESPEDIDA.matcher(plana).matches()
                        && (!fin.matches(".*[.:!?]\\W*$") || fin.matches(".*(?<![a-z])(?:no|nro|num|c\\.? ?c|t\\.? ?i|c\\.? ?e|r\\.? ?c|ppt|dra?|sra?|cra|cll?|av|apto|tel|cel)\\.?\\)?[.:]\\W*$"));
            }
            unido.append(cortado ? ' ' : '\n');
            viene = cortado;
        }
        // Las viñetas de Gmail llegan solas en un renglón, y el texto dos más abajo
        return unido.toString().replaceAll("(?m)^[ \\t]*[-•·][ \\t]*\\n(?:[ \\t]*\\n)?[ \\t]*(?=[^\\s\\-•·])", "- ");
    }

    /** Datos de una carta, una tabla o un mensaje: «Etiqueta: valor», «Etiqueta valor» y lo que se diga dentro de una frase. */
    static Map<String, String> leerTexto(String original) {
        // Los correos marcan la negrita con asteriscos: «*Usuario Afectado: ** ANA GÓMEZ **C.C: 123*»
        String texto = sinCortes(java.text.Normalizer.normalize(original, java.text.Normalizer.Form.NFC)).replaceAll("[*_\\u200B]+", " ").replaceAll("[\\t\\u00A0]", " ");
        Map<String, String> datos = new LinkedHashMap<>();
        Map<String, String> firma = new LinkedHashMap<>();
        texto = sinFirma(texto, firma);
        String quien = "pac";
        // «Nombres: Ana María» y aparte «Apellidos: Pérez»: son solo los nombres
        boolean separados = APELLIDOS_APARTE.matcher(Palabra.sinTildes(texto)).find();
        java.util.Deque<String> pendientes = new java.util.ArrayDeque<>(); // etiquetas solas en su renglón: los valores están en los siguientes
        List<String> cabecera = List.of();
        for (String linea : texto.split("\\R")) {
            if (linea.isBlank()) continue;
            if (!cabecera.isEmpty()) {
                fila(cabecera, linea, datos);
                cabecera = List.of();
                continue;
            }
            cabecera = cabecera(Palabra.sinTildes(linea));
            if (!cabecera.isEmpty()) continue;
            String plana = Palabra.sinTildes(linea);
            if (plana.length() != linea.length()) linea = plana;
            Matcher seccion = SECCION.matcher(plana);
            if (!seccion.matches()) seccion = SECCION_CORTA.matcher(plana);
            if (seccion.matches() && plana.trim().length() < 60) {
                quien = seccion.group(1) != null ? "pac" : "fam";
                pendientes.clear();
                continue;
            }
            record Tramo(String campo, int inicio, int valor) {}
            List<Tramo> tramos = new ArrayList<>();
            Matcher m = ROTULO.matcher(plana);
            while (m.find()) tramos.add(new Tramo(campoDe(m), m.start(), m.end()));
            boolean tabla = false;
            Matcher t = ROTULO_INICIAL.matcher(plana);
            if (t.find() && (tramos.isEmpty() || tramos.get(0).inicio() >= t.end())) {
                tramos.add(0, new Tramo(campoDe(t), 0, t.end()));
                tabla = true;
            }
            if (!pendientes.isEmpty() && (tramos.isEmpty() || tramos.get(0).inicio() > 0)) {
                String campo = pendientes.poll();
                if (campo.equals("Nombre") && separados) campo = "Nombres";
                boolean sirvio = asignar(campo, quien, linea.substring(0, tramos.isEmpty() ? linea.length() : tramos.get(0).inicio()), datos);
                if (!sirvio || !tramos.isEmpty()) pendientes.clear();
            }
            for (int k = 0; k < tramos.size(); k++) {
                Tramo a = tramos.get(k);
                String campo = a.campo();
                String valor = linea.substring(a.valor(), k + 1 < tramos.size() ? tramos.get(k + 1).inicio() : linea.length()).trim();
                String persona = campo.contains(":") ? campo.substring(0, 3) : quien;
                campo = campo.substring(campo.indexOf(':') + 1);
                if (campo.equals("Nombre") && separados) campo = "Nombres";
                if (!valor.isEmpty()) pendientes.clear();
                if (valor.isEmpty()) {
                    if (k == tramos.size() - 1) {
                        pendientes.add(campo);
                        if (!campo.equals("dato")) quien = persona;
                    }
                } else if (asignar(campo, persona, valor, datos) || !(tabla && k == 0)) {
                    // «Usuaria en sala…» es una frase, no una etiqueta: ahí no cambia de persona
                    quien = persona;
                }
            }
        }

        String corrido = texto.replaceAll("\\s+", " ");
        String plano = Palabra.sinTildes(corrido);
        Matcher clase = CLASIFICADA.matcher(plano);
        if (clase.find()) ponerEn(datos, "tipoPeticion", unica(TIPOS, clase.group(1)));
        for (Matcher d = DOCUMENTO_LIBRE.matcher(plano); d.find(); ) {
            String numero = documento(d.group(2));
            if (numero == null) continue;
            if (numero.equals(datos.get("famNumeroDocumento"))) {
                ponerEn(datos, "famTipoDocumento", tipoDe(d.group(1)));
                if (!numero.equals(datos.get("pacNumeroDocumento"))) continue;
            }
            // «ANA GÓMEZ, identificada con C.C. 123»: el nombre que va justo antes del documento
            Matcher antes = plano.length() == corrido.length() ? NOMBRE_ANTES.matcher(corrido.substring(0, d.start())) : null;
            String nombre = antes != null && antes.find() ? InterpretePqrsf.sinComienzo(antes.group(2)) : null;
            // Sin un nombre pegado, es de la última persona que se mencionó: «soy luis mora cc 123, mi hijo juan mora ti 456»
            String dueno = mencionadoAntes(corrido, plano, d.start(), nombre);
            if (nombre == null && "pac".equals(dueno) && !datos.containsKey("pacNumeroDocumento")) {
                datos.put("pacNumeroDocumento", numero);
                ponerEn(datos, "pacTipoDocumento", tipoDe(d.group(1)));
                continue;
            }
            // «mi cédula es…» es de quien escribe
            boolean mia = plano.substring(0, d.start()).matches(".*(?<![a-z])mi (?:numero de )?$");
            // «venezolano con PPT 512…, mi esposa Yorgelis Pérez PPT 565…»: el primero, antes de nombrar a nadie, es de quien escribe
            boolean primero = nombre == null && dueno == null && ANTES_DEL_PARIENTE.matcher(plano).region(d.end(), plano.length()).lookingAt()
                    && !OTRA_PERSONA_ANTES.matcher(plano.substring(0, d.start())).find();
            boolean quienEscribe = nombre != null && antes.group(1) != null || nombre == null && mia || primero || "fam".equals(dueno);
            if (quienEscribe) {
                ponerEn(datos, "famNumeroDocumento", numero);
                ponerEn(datos, "famTipoDocumento", tipoDe(d.group(1)));
                if (nombre != null) nombreCompleto(nombre, "fam", datos);
                continue;
            }
            // El tipo solo si es del mismo número que ya se había encontrado
            if (!numero.equals(datos.getOrDefault("pacNumeroDocumento", numero))) continue;
            datos.put("pacNumeroDocumento", numero);
            ponerEn(datos, "pacTipoDocumento", tipoDe(d.group(1)));
            if (nombre != null) nombreCompleto(nombre, "pac", datos);
        }
        leerFrases(texto, datos);
        // La firma es de quien escribe: vale más que un nombre suelto en el mensaje solo si allí no se dijo
        if (datos.containsKey("famPrimerNombre") && !Palabra.clave(datos.get("famPrimerNombre")).equals(Palabra.clave(firma.get("famPrimerNombre")))) {
            firma.keySet().removeIf(k -> k.contains("Nombre") || k.contains("Apellido"));
        } else if (firma.containsKey("famPrimerApellido")) {
            datos.keySet().removeIf(k -> k.matches("fam(Primer|Segundo)(Nombre|Apellido)"));
        }
        firma.forEach(datos::putIfAbsent);
        return datos;
    }

    private static final Pattern ANTES_DEL_PARIENTE = Pattern.compile("(?s).*?(?<![a-z])" + InterpretePqrsf.PARIENTE + "(?![a-z]).*?" + DOCUMENTO_LIBRE.pattern());
    private static final Pattern OTRA_PERSONA_ANTES = Pattern.compile("(?<![a-z])(?:" + InterpretePqrsf.PARIENTE + "|paciente|usuari[oa]|afiliad[oa])(?![a-z])");
    private static final Pattern APELLIDOS_APARTE = Pattern.compile("(?:^|\\n|[ |])(?<!y )(?:primer )?apellidos?(?: completos)?\\s*[:=]|(?:^|\\n)\\s*apellidos(?! y)\\b");
    private static final Pattern DESPEDIDA = Pattern.compile("^\\W*(?:muy |quedo |cordial(?:es)? )?(?:atentamente|atte|att|cordialmente|atent[oa]s?|saludos?|firma(?:do)?(?: del? \\w+)?|(?:muchas |mil )?gracias)\\b[^a-z]*(?:por su (?:atencion|ayuda|colaboracion)\\W*)?$");

    /** Lee la firma del final («Atentamente, Marta Rojas, C.C. …»), que es de quien escribe, y devuelve el texto sin ella. */
    private static String sinFirma(String texto, Map<String, String> firma) {
        String[] lineas = texto.split("\\R");
        int inicio = -1;
        for (int i = 0; i < lineas.length; i++) {
            long quedan = Arrays.stream(lineas, i + 1, lineas.length).filter(l -> !l.isBlank()).count();
            if (quedan > 0 && quedan <= 8 && DESPEDIDA.matcher(Palabra.sinTildes(lineas[i]).trim()).matches()) {
                inicio = i;
                break;
            }
        }
        if (inicio < 0) return texto;
        List<String> bloque = Arrays.stream(lineas, inicio + 1, lineas.length).map(String::trim).filter(l -> !l.isEmpty()).toList();
        // El cargo de un funcionario: firma la entidad, no la persona que se queja
        if (Palabra.sinTildes(String.join(" ", bloque)).matches(".*(?<![a-z])(?:coordinador|gestor|analista|auxiliar|director|jefe|asesor|profesional|gerente|eps|s\\.a\\.?s?|nit|area|departamento|pqrs?f?)(?:a|es)?(?![a-z]).*")) {
            return String.join("\n", Arrays.copyOfRange(lineas, 0, inicio));
        }
        boolean conNombre = false;
        for (String l : bloque) {
            String plana = Palabra.sinTildes(l);
            if (!conNombre) {
                String n = InterpretePqrsf.alComienzo(l.replaceFirst("^(?i:nombre\\s*:?)\\s*", ""));
                if (n != null && n.split(" ").length >= 2) {
                    firma.putAll(partirNombre(n, "fam"));
                    conNombre = true;
                }
            }
            Matcher d = DOCUMENTO_LIBRE.matcher(plana);
            if (d.find()) {
                ponerEn(firma, "famNumeroDocumento", documento(d.group(2)));
                ponerEn(firma, "famTipoDocumento", tipoDe(d.group(1)));
            }
            Matcher t = TELEFONO_LIBRE.matcher(plana);
            if (t.find()) ponerEn(firma, "famTelefono", telefono(t.group(1)));
            if (plana.matches("^(?:direccion\\W*)?(?:calle|cll|cl|carrera|cra|kra|kr|avenida|av|diagonal|transversal|manzana|mz)\\b.*\\d.*")) {
                ponerEn(firma, "famDireccion", l.replaceFirst("^(?i:direcci[oó]n\\W*)", ""));
            }
        }
        if (firma.isEmpty()) return texto;
        return String.join("\n", Arrays.copyOfRange(lineas, 0, inicio));
    }

    /** Títulos de una tabla en un solo renglón («Nombre Documento Teléfono»); vacío si el renglón trae algo más. */
    private static List<String> cabecera(String plana) {
        List<String> campos = new ArrayList<>();
        String resto = plana.trim();
        while (!resto.isEmpty()) {
            Matcher m = ROTULO_INICIAL.matcher(resto);
            if (!m.find() || m.end() == 0 || resto.substring(0, m.end()).contains(":")) return List.of();
            campos.add(campoDe(m));
            resto = resto.substring(m.end()).trim();
        }
        return campos.size() >= 3 && campos.stream().anyMatch(c -> c.endsWith("Nombre")) ? campos : List.of();
    }

    /** Valores debajo de esos títulos: se reconocen por su forma, porque el renglón no dice dónde termina cada columna. */
    private static void fila(List<String> cabecera, String linea, Map<String, String> datos) {
        String quien = cabecera.stream().anyMatch(c -> c.equals("fam:Nombre")) ? "fam" : "pac";
        String n = InterpretePqrsf.alComienzo(linea.replaceFirst("^[\\d\\s.\\-/]+", ""));
        if (n != null) nombreCompleto(n, quien, datos);
        String plana = Palabra.sinTildes(linea);
        Matcher t = TELEFONO_LIBRE.matcher(plana);
        String sinTelefono = plana;
        for (int desde = 0; cabecera.contains("Telefono") && t.find(desde); desde = t.end()) {
            // Una cédula de diez dígitos puede empezar por 3: el teléfono es el último
            ponerEn(datos, quien + "Telefono", telefono(t.group(1)));
            sinTelefono = plana.substring(0, t.start()) + " | " + plana.substring(t.end());
        }
        Matcher d = Pattern.compile("(?<![\\d/-])\\d{1,3}(?:\\.\\d{3}){1,3}(?!\\d)|(?<![\\d/-])\\d{6,11}(?![\\d/-])").matcher(sinTelefono);
        if (d.find()) ponerEn(datos, quien + "NumeroDocumento", documento(d.group()));
        Matcher tipo = DOCUMENTO_LIBRE.matcher(sinTelefono);
        if (tipo.find()) ponerEn(datos, quien + "TipoDocumento", tipoDe(tipo.group(1)));
    }

    private static final Pattern RELATO = Pattern.compile("^\\W*(?:\\d\\W*)?(?:descripcion(?: (?:de|del) .{2,60}?)?|motivo(?: de (?:la |el )?\\w+)?|hechos|relato|detalles?(?: del? .{2,40}?)?|manifestacion|narracion(?: .{2,30}?)?|(?:queja|reclamo|peticion|solicitud|sugerencia))\\s*(?::\\s*(.*)|$)");

    /** Lo que cuenta la persona en un documento con títulos («Descripción de los hechos: …»); null si no tiene esa parte. */
    static String relato(String carta) {
        StringBuilder texto = new StringBuilder();
        boolean dentro = false;
        for (String linea : carta.replaceAll("[*_]+", " ").split("\\R")) {
            String plana = Palabra.sinTildes(linea).trim();
            if (!dentro) {
                Matcher m = RELATO.matcher(plana);
                if (!m.matches()) continue;
                dentro = true;
                if (m.group(1) != null) texto.append(linea.substring(linea.indexOf(':') + 1).trim());
                continue;
            }
            Matcher rotulo = ROTULO.matcher(plana);
            if (DESPEDIDA.matcher(plana).matches() || SECCION.matcher(plana).matches() || rotulo.find() && rotulo.start() == 0
                    || plana.matches("^(?:firma|forma en la que|observaciones).*")) {
                if (texto.length() >= 25) break;
                texto.setLength(0);
                dentro = RELATO.matcher(plana).matches();
                continue;
            }
            if (!linea.isBlank()) texto.append(texto.isEmpty() ? "" : "\n").append(linea.trim());
        }
        return texto.length() >= 25 ? texto.toString() : null;
    }

    private static final Pattern NOMBRE_ANTES = Pattern.compile(
            "(?:(?<!\\p{L})(?i:(yo|mi nombre es|me llamo)),?\\s+)?((?:\\p{Lu}[\\p{L}]+\\s+)(?:(?:(?:de|del|la|las|los)\\s+)*\\p{Lu}[\\p{L}]+\\s*){1,4})"
                    + "[,(\\-–\\s]*(?i:(?:identificad[oa]s?|portador[a]?|titular|mayor de edad)[ ,]*)*(?i:con (?:el |la )?(?:n[uú]mero de )?(?:documento(?: de identidad)?,? ?)?|de la )?$");

    /** De quién se venía hablando antes de esa posición («fam», «pac»); null si no se nombró a nadie cerca o si fue a alguien distinto de {@code pegado}. */
    private static String mencionadoAntes(String corrido, String plano, int hasta, String pegado) {
        if (corrido.length() != plano.length()) corrido = plano;
        String dueno = null;
        for (Matcher m = PRESENTA.matcher(plano); m.find() && m.end() < hasta; ) {
            String nombre = InterpretePqrsf.alComienzo(corrido.substring(m.end(), hasta), sePresenta(m));
            if (nombre != null && hasta - m.end() - nombre.length() < 60 && (pegado == null || pegado.contains(nombre.split(" ")[0]))) dueno = m.group(1) != null ? "fam" : "pac";
        }
        return dueno;
    }

    /** Después de «me llamo» o «att.» viene un nombre, aunque no sea de los conocidos y esté en minúsculas. */
    private static boolean sePresenta(Matcher m) {
        return m.group(1) != null && m.group(1).matches("(?:mi nombre|me llamo|att|atent).*");
    }

    private static String campoDe(Matcher m) {
        for (int g = 1; g <= m.groupCount(); g++) if (m.group(g) != null) return ROTULOS[g - 1][0];
        return "dato";
    }

    static String tipoDe(String escrito) {
        String tipo = Palabra.clave(escrito);
        if (tipo.matches("documento.*|identificad.*")) return null;
        if (tipo.matches("ppt|permisoporproteccion.*")) return "Permiso por protección personal";
        if (tipo.equals("pep")) return "Permiso especial de permanencia";
        return tipo.equals("cedula") ? "Cedula Ciudadanía" : unica(DOCUMENTOS, tipo.length() == 2 ? tipo : escrito);
    }

    /** Guarda el valor si de verdad es de ese tipo de dato (un teléfono con sus dígitos, un nombre que parezca nombre…). */
    private static boolean asignar(String campo, String quien, String valor, Map<String, String> datos) {
        String v = valor.replaceAll("^[\\s:;,.|\\-–]+|[\\s;,|\\-–]+$", "").trim();
        if (v.isEmpty()) return false;
        // «EPS: No informado» es un dato que falta, no una EPS (pero en población «Ninguno» sí es una respuesta)
        if (!campo.equals("Poblacion") && SIN_DATO.matcher(Palabra.sinTildes(v)).matches()) return true;
        int antes = datos.size();
        switch (campo) {
            case "Nombre" -> {
                // «Usuario: 13444555 - QUINTERO PEDRO»: el documento va primero
                Matcher d = Pattern.compile("^(?:[A-Za-z]{2}\\W*)?(\\d[\\d.]{5,12})\\s*[-–,:]?\\s*(?=\\p{L})").matcher(v);
                if (d.find()) {
                    ponerEn(datos, quien + "NumeroDocumento", documento(d.group(1)));
                    v = v.substring(d.end());
                }
                nombreCompleto(v, quien, datos);
            }
            case "Nombres" -> {
                String[] n = limpiar(v);
                if (n.length > 0 && n.length <= 3 && !NO_ES_NOMBRE.matcher(Palabra.sinTildes(v)).matches()) {
                    ponerEn(datos, quien + "PrimerNombre", n[0]);
                    if (n.length > 1) ponerEn(datos, quien + "SegundoNombre", String.join(" ", Arrays.copyOfRange(n, 1, n.length)));
                }
            }
            case "Apellidos" -> {
                String[] a = limpiar(v);
                if (a.length > 0 && a.length <= 3 && !NO_ES_NOMBRE.matcher(Palabra.sinTildes(v)).matches()) {
                    ponerEn(datos, quien + "PrimerApellido", a[0]);
                    if (a.length > 1) ponerEn(datos, quien + "SegundoApellido", String.join(" ", Arrays.copyOfRange(a, 1, a.length)));
                }
            }
            case "ApellidosNombres" -> {
                String[] coma = v.split(",", 2);
                String[] n = limpiar(v.split("\\d|(?<!\\p{L})(?i:c\\.?c|t\\.?i)(?!\\p{L})")[0].replace(",", " "));
                int apellidos = coma.length == 2 ? limpiar(coma[0]).length : n.length > 2 ? 2 : 1;
                if (n.length >= 2 && n.length <= 6 && apellidos < n.length && !datos.containsKey(quien + "PrimerNombre")) {
                    asignar("Apellidos", quien, String.join(" ", Arrays.copyOfRange(n, 0, apellidos)), datos);
                    asignar("Nombres", quien, String.join(" ", Arrays.copyOfRange(n, apellidos, n.length)), datos);
                }
            }
            case "PrimerNombre", "SegundoNombre", "PrimerApellido", "SegundoApellido" -> {
                if (v.length() <= 40 && !NO_ES_NOMBRE.matcher(Palabra.sinTildes(v)).matches()) ponerEn(datos, quien + campo, nombre(v));
            }
            case "TipoDocumento" -> {
                ponerEn(datos, quien + campo, unica(DOCUMENTOS, v));
                Matcher d = DOCUMENTO_LIBRE.matcher(Palabra.sinTildes(v));
                if (d.find()) ponerEn(datos, quien + "NumeroDocumento", documento(d.group(2)));
            }
            case "NumeroDocumento" -> {
                Matcher n = Pattern.compile("(?<!\\d)" + NUMERO).matcher(v);
                if (n.find() && n.start() < 40) {
                    ponerEn(datos, quien + campo, documento(n.group()));
                    Matcher d = DOCUMENTO_LIBRE.matcher(Palabra.sinTildes(v));
                    if (d.find()) ponerEn(datos, quien + "TipoDocumento", tipoDe(d.group(1)));
                }
            }
            case "Telefono" -> ponerEn(datos, quien + campo, telefono(v));
            // Una dirección trae número: «Residencia en malas condiciones» no lo es
            case "Direccion" -> { if (v.matches(".*\\d.*") && v.length() <= 200) ponerEn(datos, quien + campo, v); }
            // El de quien radica es al que hay que responderle
            case "Email" -> ponerEn(datos, quien.equals("pac") ? "pacEmail" : "respCorreo", correo(v));
            case "Entidad" -> {
                // «Régimen Contributivo – Nueva EPS»: son dos datos
                Matcher r = REGIMEN_Y_EPS.matcher(v);
                if (r.matches()) {
                    ponerEn(datos, "pacRegimen", unica(REGIMENES, r.group(1)));
                    v = r.group(2);
                }
                if (v.length() <= 60 && v.matches("^[\\p{Lu}\\d].*")) ponerEn(datos, "pacEntidad", v);
            }
            case "Regimen" -> ponerEn(datos, "pacRegimen", unica(REGIMENES, v));
            case "Poblacion" -> ponerEn(datos, "pacPoblacion", unica(POBLACIONES, v));
            case "Tipo" -> ponerEn(datos, "tipoPeticion", unica(TIPOS_IA, v));
            default -> { return true; }
        }
        return datos.size() > antes;
    }

    /** Datos que entregó la IA, con las mismas comprobaciones que los leídos: lo que no sea válido se descarta. */
    static Map<String, String> deIa(ComprensionIa.Analisis a) {
        Map<String, String> datos = new LinkedHashMap<>();
        if (!a.esPqrsf()) return datos;
        ponerEn(datos, "tipoPeticion", unica(TIPOS_IA, a.tipo()));
        ponerEn(datos, "descripcionPeticion", a.descripcion());
        ponerEn(datos, "pacEmail", correo(a.correoPaciente()));
        ponerEn(datos, "pacEntidad", a.eps());
        ponerEn(datos, "pacRegimen", unica(REGIMENES, a.regimen()));
        deIa("pac", a.paciente(), datos);
        deIa("fam", a.familiar(), datos);
        return datos;
    }

    private static void deIa(String quien, ComprensionIa.Persona p, Map<String, String> datos) {
        if (p == null) return;
        ponerEn(datos, quien + "PrimerNombre", nombre(p.primerNombre()));
        ponerEn(datos, quien + "SegundoNombre", nombre(p.segundoNombre()));
        ponerEn(datos, quien + "PrimerApellido", nombre(p.primerApellido()));
        ponerEn(datos, quien + "SegundoApellido", nombre(p.segundoApellido()));
        ponerEn(datos, quien + "TipoDocumento", unica(DOCUMENTOS, p.tipoDocumento()));
        ponerEn(datos, quien + "NumeroDocumento", documento(p.numeroDocumento()));
        ponerEn(datos, quien + "Telefono", telefono(p.telefono()));
        ponerEn(datos, quien + "Direccion", p.direccion());
    }

    private static final List<Opcion> TIPOS_IA = java.util.stream.Stream.concat(TIPOS.stream(), java.util.stream.Stream.of(new Opcion("(T) Tutela", "tutela"))).toList();

    /** «mi nombre es Ana Gómez», «el paciente Luis Rojas», «mi mamá rosa lima»: lo que sigue puede ser un nombre. */
    private static final Pattern PRESENTA = Pattern.compile("(?<![a-z])(?:(mi nombre(?: completo)? es|me llamo|yo,?|soy (?:el|la|su) (?:mama|papa|madre|padre|hij[oa]|espos[oa]|herman[oa]|niet[oa]|ti[oa]|sobrin[oa]|nuera|yerno|acudiente|cuidadora?)(?! de)|soy|habla|le escribe|att[e.]?[.,:]?|atentamente,?|cordialmente,?)|(?:el|la|del|al) (?:paciente|usuari[oa]|afiliad[oa]|senora?|sra?\\.?|nin[oa]|menor)"
            + "|(?:en (?:representacion|nombre)|acudiente|cuidadora?|hij[oa]|madre|padre|mama|papa|espos[oa]|familiar) (?:de (?:la |el )?|del )(?:senora? |paciente |usuari[oa] )?"
            + "|" + InterpretePqrsf.PARIENTE + "(?: se llama| es|,)?(?: don| dona| el senor| la senora)?(?: de \\d{1,2} (?:anos|meses))?),?\\s+");
    private static final Pattern EPS_LIBRE = Pattern.compile("(?<!\\p{L})(?:EPS\\s+((?:\\p{Lu}[\\p{L}]*\\s?){1,3})|((?:\\p{Lu}[\\p{L}]*\\s){1,2}EPS)(?!\\p{L})"
            + "|(?i:(nueva eps|sanitas|savia salud|coosalud|salud total|famisanar|compensar|mutual ser|emssanar|asmet salud|cajacopi|capital salud|aliansalud|sura))(?!\\p{L}))");
    private static final Pattern TELEFONO_LIBRE = Pattern.compile("(?<!\\d)(?:\\+?57[ -]?)?(3\\d{2}[ .-]?\\d{3}[ .-]?\\d{2}[ .-]?\\d{2}|60\\d[ .-]?\\d{3}[ .-]?\\d{2}[ .-]?\\d{2})(?!\\d)");

    /** Lo que se dice en medio de una frase, sin etiqueta. */
    private static void leerFrases(String texto, Map<String, String> datos) {
        String corrido = texto.replaceAll("\\s+", " ");
        String plano = Palabra.sinTildes(corrido);
        if (plano.length() != corrido.length()) corrido = plano;
        for (Matcher m = PRESENTA.matcher(plano); m.find(); ) {
            // Quien dice «mi nombre es» es quien escribe; a quien menciona es el paciente
            String quien = m.group(1) != null ? "fam" : "pac";
            String hallado = InterpretePqrsf.alComienzo(corrido.substring(m.end()), sePresenta(m));
            if (hallado == null || datos.containsKey(quien + "PrimerNombre") || datos.containsKey(quien + "PrimerApellido")) continue;
            String[] partes = limpiar(hallado);
            // Un nombre solo («mi mamá Rosa»): se guarda si es un nombre conocido
            if (partes.length > 1) datos.putAll(partirNombre(hallado, quien));
            else if (partes.length == 1 && InterpretePqrsf.esNombreComun(partes[0])) datos.put(quien + "PrimerNombre", partes[0]);
        }
        ponerEn(datos, "pacEntidad", InterpretePqrsf.entidad(plano));
        Matcher eps = EPS_LIBRE.matcher(corrido);
        if (eps.find()) {
            String nombre = eps.group(1) != null ? InterpretePqrsf.alComienzo(eps.group(1)) : eps.group(2) != null ? eps.group(2) : eps.group(3);
            if (nombre != null && !Palabra.sinTildes(nombre).matches("(?:.* )?(?:la|mi|su|una?|de|pqrs?f?|usuari[oa]s?|senores|coordinador\\w*|documento|telefono|celular|nombre|cedula|direccion) eps")) ponerEn(datos, "pacEntidad", NombrePersona.capitalizar(nombre).replace("Eps", "EPS"));
        }
        // Un teléfono suelto es el de quien escribe
        Matcher tel = TELEFONO_LIBRE.matcher(corrido);
        while (tel.find()) {
            String numero = telefono(tel.group(1));
            // «y su celular es…», hablando del paciente
            if (corrido.length() == plano.length() && InterpretePqrsf.telefonoDelPaciente(plano.substring(Math.max(0, tel.start() - 90), tel.start()))
                    && datos.containsKey("pacPrimerNombre")) ponerEn(datos, "pacTelefono", numero);
            if (numero != null && !numero.equals(datos.get("pacTelefono"))) ponerEn(datos, "famTelefono", numero);
        }
    }

    static void ponerEn(Map<String, String> datos, String campo, String valor) {
        if (valor != null && !valor.isBlank()) datos.putIfAbsent(campo, valor.trim());
    }

    /** Guarda el nombre si lo parece: de 2 a 7 palabras con mayúscula inicial (o el documento pegado: «Ana Gómez C.C. 123»). */
    private static void nombreCompleto(String valor, String quien, Map<String, String> datos) {
        if (datos.containsKey(quien + "PrimerNombre") || datos.containsKey(quien + "PrimerApellido")) return;
        String v = valor.split("[,;(|\\d]|\\s[-–]\\s|(?<!\\p{L})(?i:c\\.?\\s?c|t\\.?\\s?i|r\\.?\\s?c|c\\.?\\s?e|c[eé]dula|identificad[oa])(?!\\p{L})")[0].trim();
        v = v.replaceFirst("^(?i:(?:el |la )?(?:señora?|sra?|don|doña)\\.?\\s+)", "");
        String limpio = nombre(v);
        if (limpio == null) return;
        String[] p = limpio.split(" ");
        boolean mayusculas = Arrays.stream(p).allMatch(x -> Character.isUpperCase(x.charAt(0)) || x.matches("de|del|la|las|los|san"));
        if (p.length < 2 || p.length > 7 || !mayusculas || NO_ES_NOMBRE.matcher(Palabra.sinTildes(limpio)).matches()) return;
        datos.putAll(partirNombre(v, quien));
    }

    /** «Ana María Pérez Gómez» → nombres y apellidos. Con dos palabras: nombre y apellido; con tres: un nombre y dos apellidos. */
    static Map<String, String> partirNombre(String completo, String quien) {
        List<String> p = new ArrayList<>(List.of(limpiar(completo == null ? "" : completo.split("[,;(]")[0])));
        if (p.isEmpty()) return Map.of();
        // «PÉREZ GÓMEZ ANA MARÍA»: los listados ponen primero los apellidos
        if (p.size() >= 3 && !InterpretePqrsf.esNombreComun(p.get(0)) && !InterpretePqrsf.esNombreComun(p.get(1)) && InterpretePqrsf.esNombreComun(p.get(2))) {
            List<String> apellidos = List.copyOf(p.subList(0, 2));
            p.subList(0, 2).clear();
            p.addAll(apellidos);
        }
        Map<String, String> datos = new LinkedHashMap<>();
        int n = p.size();
        datos.put(quien + "PrimerNombre", p.get(0));
        if (n == 2) datos.put(quien + "PrimerApellido", p.get(1));
        if (n == 3 && InterpretePqrsf.esNombreComun(p.get(1)) && (InterpretePqrsf.esNombreComun(p.get(0)) || !InterpretePqrsf.esNombreComun(p.get(2)))) {
            // «Ana María Pérez»: dos nombres y un apellido
            datos.put(quien + "SegundoNombre", p.get(1));
            datos.put(quien + "PrimerApellido", p.get(2));
        } else if (n >= 3) {
            if (n > 3) datos.put(quien + "SegundoNombre", String.join(" ", p.subList(1, n - 2)));
            datos.put(quien + "PrimerApellido", p.get(n - 2));
            datos.put(quien + "SegundoApellido", p.get(n - 1));
        }
        return datos;
    }

    // -------------------------------------------------------------- Limpieza

    /** Las palabras de un nombre; «de la Cruz» cuenta como una sola. */
    private static String[] limpiar(String v) {
        // «Teresa Jaimes Vda. de Ortiz»: el apellido es Jaimes
        String limpio = nombre(v == null ? null : v.replaceAll("(?i)(?<!\\p{L})(?:vda|viuda)\\.?(?:\\s+de(?:\\s+(?:la|los|las))?\\s+\\p{L}+)?", " "));
        if (limpio == null) return new String[0];
        List<String> p = new ArrayList<>(List.of(limpio.split(" ")));
        for (int i = p.size() - 2; i >= 0; i--) {
            if (p.get(i).toLowerCase().matches("de|del|la|las|los|san")) p.set(i, p.get(i) + " " + p.remove(i + 1));
        }
        return p.toArray(String[]::new);
    }

    static String nombre(String v) {
        if (v == null) return null;
        String t = v.replaceAll("[^\\p{L}\\p{M}' \\-]", " ").replaceAll("\\s+", " ").trim();
        return t.matches(".*\\p{L}{2}.*") ? t : null;
    }

    /** Número de documento: solo dígitos (de 3 a 15). */
    static String documento(String v) {
        String n = v == null ? "" : v.replaceAll("\\D", "");
        return n.matches("\\d{3,15}") ? n : null;
    }

    /** Teléfono con el formato del sistema («+57 3001234567»), o null si está incompleto. */
    static String telefono(String v) {
        if (v == null) return null;
        Matcher extranjero = Pattern.compile("\\+(?!57)(\\d{1,4})[ -](\\d[\\d ]{6,16})").matcher(v);
        if (extranjero.find()) return "+" + extranjero.group(1) + " " + extranjero.group(2).replace(" ", "");
        // Puede traer dos números: «300 123 4567 / 604 123 4567»
        for (String parte : v.split("[/,;]|\\s-\\s|\\sy\\s|\\so\\s")) {
            String n = parte.replaceAll("\\D", "").replaceFirst("^(00)?57(?=(3\\d|60)\\d{8}$)", "");
            if (n.matches("3\\d{9}|60\\d{8}")) return "+57 " + n;
        }
        return null;
    }

    static String correo(String v) {
        if (v == null) return null;
        // En un PDF un correo largo puede venir partido en dos renglones
        Matcher m = Pattern.compile("[\\w.%+-]+@[\\w-]+(\\.[\\w-]+)+").matcher(v);
        return m.find() || (m = m.reset(v.replaceAll("\\s+", ""))).find() ? m.group().toLowerCase() : null;
    }
}
