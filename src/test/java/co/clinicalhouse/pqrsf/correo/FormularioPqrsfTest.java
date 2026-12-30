package co.clinicalhouse.pqrsf.correo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Lectura del formato PSIAU-FO-05 en PDF y Word. Todos los datos son inventados. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class FormularioPqrsfTest {

    static byte[] recurso(String nombre) throws IOException {
        try (var e = FormularioPqrsfTest.class.getResourceAsStream("/correo/" + nombre)) {
            return e.readAllBytes();
        }
    }

    /** Documento de Word mínimo con ese contenido. */
    static byte[] word(String cuerpo) throws IOException {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(salida)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>" + cuerpo + "</w:body></w:document>")
                    .getBytes(StandardCharsets.UTF_8));
        }
        return salida.toByteArray();
    }

    static String p(String texto) {
        return "<w:p><w:r><w:t xml:space=\"preserve\">" + texto + "</w:t></w:r></w:p>";
    }

    /** Fila de tabla con celdas del mismo ancho. */
    static String tabla(String[]... filas) {
        StringBuilder t = new StringBuilder("<w:tbl><w:tblGrid>");
        int columnas = filas[0].length;
        for (int i = 0; i < columnas; i++) t.append("<w:gridCol w:w=\"").append(10800 / columnas).append("\"/>");
        t.append("</w:tblGrid>");
        for (String[] f : filas) {
            t.append("<w:tr>");
            for (String c : f) t.append("<w:tc>").append(p(c)).append("</w:tc>");
            t.append("</w:tr>");
        }
        return t.append("</w:tbl>").toString();
    }

    static byte[] formatoWord() throws IOException {
        return word(p("FORMATO PETICIÓN, QUEJA, RECLAMO, SUGERENCIA O FELICITACIÓN") + p("1. DATOS BÁSICOS")
                + p("DATOS PERSONALES DEL FAMILIAR, CUIDADOR Y/O ACOMPAÑANTE:")
                + tabla(new String[]{"Primer Apellido", "Segundo Apellido", "Primer Nombre", "Segundo Nombre"}, new String[]{"ROJAS", "", "MARTA", ""})
                + p("(Marque con una X una única opción)")
                + tabla(new String[]{"Tipo de documento T.D", "Cédula Ciudadanía X", "Tarjeta identidad", "N° T.D 43.111.222"})
                + tabla(new String[]{"Dirección Domicilio", "Calle 10 # 20-30", "Teléfono", "300 111 2233"})
                + p("DATOS DEL PACIENTE:")
                + tabla(new String[]{"Primer Apellido", "Segundo Apellido", "Primer Nombre", "Segundo Nombre"},
                        new String[]{"MARTINEZ GUTIERREZ", "MARIN", "PEDRO", "JOSE"})
                + tabla(new String[]{"Tipo de documento T.D", "Cédula Ciudadanía", "", "Tarjeta identidad", "X", "N° T.D", "1020304050"})
                + tabla(new String[]{"Dirección Domicilio", "Carrera 45 # 12-08 apartamento 301 barrio El Poblado", "Teléfono", "(604) 444 55 66"})
                + p("E-Mail: pedro.prueba@example.com")
                + tabla(new String[]{"Régimen de afiliación al SGSSS", "Subsidiado", "ENTIDAD:", "Savia Salud EPS"})
                + tabla(new String[]{"Tipo de población:", "☐ Adulto Mayor", "☒ Mujer Gestante", "☐ Víctimas"})
                + p("Seleccione: ( ) Petición ( ) Queja (X) Reclamo ( ) Sugerencia ( ) Felicitación")
                + p("2. DESCRIPCIÓN DE LA PETICIÓN, QUEJA, RECLAMO, SUGERENCIA O FELICITACIÓN")
                + p("No me entregaron el medicamento.") + p("Mi teléfono: es el mismo.")
                + p("Forma en la que desea recibir la respuesta a su petición. (Marque con una X una única opción)")
                + tabla(new String[]{"A- Domicilio", "", "Dirección Completa", ""}, new String[]{"C- Correo Electrónico", "X", "Dirección correo", "marta.prueba@example.com"})
                + p("Observaciones") + p("Ninguna por ahora.") + p("FIRMA ______ C.C. 43111222"));
    }

    private static Map<String, String> leer(String nombre, byte[] contenido) throws Exception {
        return FormularioPqrsf.leerFormato(LectorAnexos.leer(nombre, contenido));
    }

    @Test
    void leeElPdfDelFormato() throws Exception {
        assertThat(leer("f.pdf", recurso("formato-queja.pdf"))).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("famPrimerApellido", "Rojas"), Map.entry("famSegundoApellido", "Lima"),
                Map.entry("famPrimerNombre", "Marta"), Map.entry("famSegundoNombre", "Elena"),
                Map.entry("famTipoDocumento", "Cedula Ciudadanía"), Map.entry("famNumeroDocumento", "43111222"),
                Map.entry("famDireccion", "Calle 10 # 20-30"), Map.entry("famTelefono", "+57 3001112233"),
                Map.entry("pacPrimerApellido", "De La Cruz"), Map.entry("pacSegundoApellido", "Marín"),
                Map.entry("pacPrimerNombre", "Pedro"), Map.entry("pacSegundoNombre", "José"),
                Map.entry("pacTipoDocumento", "Tarjeta de Identidad"), Map.entry("pacNumeroDocumento", "1020304050"),
                Map.entry("pacEmail", "pedro.prueba@example.com"),
                Map.entry("pacDireccion", "Carrera 45 # 12-08 apto 301, barrio El Poblado, unidad residencial Los Almendros, torre 2"),
                Map.entry("pacTelefono", "+57 6044445566"), Map.entry("pacRegimen", "Régimen Contributivo"),
                Map.entry("pacEntidad", "EPS Sura"), Map.entry("pacPoblacion", "Usuario con debilidad manifiesta"),
                Map.entry("tipoPeticion", "(Q) Queja"),
                Map.entry("descripcionPeticion", "La cita fue cancelada sin avisar.\nEl teléfono del centro no contesta y la dirección no responde."),
                Map.entry("observaciones", "Entidad avisada."), Map.entry("medioRespuesta", "C"),
                Map.entry("respCorreo", "marta.prueba@example.com"), Map.entry("firmaDocumento", "43111222")));
    }

    @Test
    void leeOtrasOpcionesYNoInventaLoVacio() throws Exception {
        Map<String, String> d = leer("f.pdf", recurso("formato-reclamo.pdf"));
        assertThat(d).containsEntry("famTipoDocumento", "Cédula de Extranjería")
                .containsEntry("pacTipoDocumento", "Permiso especial de permanencia").containsEntry("pacPrimerApellido", "Ossa")
                .containsEntry("pacPrimerNombre", "Pedro").containsEntry("pacPoblacion", "Víctimas").containsEntry("pacRegimen", "Especial")
                .containsEntry("pacEntidad", "Nueva EPS").containsEntry("tipoPeticion", "(R) Reclamo").containsEntry("medioRespuesta", "A")
                .containsEntry("respDireccion", "Calle 1 # 2-3").containsEntry("respBarrio", "Laureles").containsEntry("respMunicipio", "Medellín")
                .doesNotContainKeys("pacSegundoApellido", "pacSegundoNombre", "observaciones", "respCorreo");
    }

    @Test
    void leeElFormatoEnWord() throws Exception {
        Map<String, String> d = leer("f.docx", formatoWord());
        assertThat(d).containsEntry("famPrimerApellido", "ROJAS").containsEntry("famPrimerNombre", "MARTA")
                .containsEntry("famTipoDocumento", "Cedula Ciudadanía").containsEntry("famNumeroDocumento", "43111222")
                .containsEntry("famDireccion", "Calle 10 # 20-30").containsEntry("famTelefono", "+57 3001112233")
                .containsEntry("pacPrimerApellido", "MARTINEZ GUTIERREZ").containsEntry("pacSegundoApellido", "MARIN")
                .containsEntry("pacPrimerNombre", "PEDRO").containsEntry("pacSegundoNombre", "JOSE")
                .containsEntry("pacTipoDocumento", "Tarjeta de Identidad").containsEntry("pacNumeroDocumento", "1020304050")
                .containsEntry("pacDireccion", "Carrera 45 # 12-08 apartamento 301 barrio El Poblado").containsEntry("pacTelefono", "+57 6044445566")
                .containsEntry("pacEmail", "pedro.prueba@example.com").containsEntry("pacRegimen", "Régimen Subsidiado")
                .containsEntry("pacEntidad", "Savia Salud EPS").containsEntry("pacPoblacion", "Mujer gestante")
                .containsEntry("tipoPeticion", "(R) Reclamo")
                .containsEntry("descripcionPeticion", "No me entregaron el medicamento.\nMi teléfono: es el mismo.")
                .containsEntry("medioRespuesta", "C").containsEntry("respCorreo", "marta.prueba@example.com")
                .containsEntry("observaciones", "Ninguna por ahora.").containsEntry("firmaDocumento", "43111222")
                .doesNotContainKeys("famSegundoApellido", "famSegundoNombre", "respDireccion");
    }

    @Test
    void elFormatoSinDiligenciarNoDaDatos() throws Exception {
        byte[] vacio = word(p("DATOS DEL PACIENTE:")
                + tabla(new String[]{"Primer Apellido", "Segundo Apellido", "Primer Nombre", "Segundo Nombre"}, new String[]{"", "", "", ""})
                + p("Régimen de afiliación al SGSSS ______ ENTIDAD: ______") + p("Tipo de población: Adulto Mayor ☐ Etnia ☐")
                + p("Seleccione: (P) Petición (Q) Queja (R) Reclamo")
                + p("2. DESCRIPCIÓN DE LA PETICIÓN, QUEJA, RECLAMO, SUGERENCIA O FELICITACIÓN"));
        assertThat(leer("f.docx", vacio)).isEmpty();
    }

    @Test
    void leeUnaCarta() {
        Map<String, String> d = FormularioPqrsf.leerTexto("Buenas tardes:\nNombre del paciente: Ana María de la Cruz Gómez\nEPS: Sura\n"
                + "Celular: 300-123-4567\nIdentificada con C.C. No. 1.020.304.050 de Medellín");
        assertThat(d).containsEntry("pacPrimerNombre", "Ana").containsEntry("pacSegundoNombre", "María")
                .containsEntry("pacPrimerApellido", "de la Cruz").containsEntry("pacSegundoApellido", "Gómez")
                .containsEntry("pacEntidad", "Sura").containsEntry("pacTelefono", "+57 3001234567")
                .containsEntry("pacTipoDocumento", "Cedula Ciudadanía").containsEntry("pacNumeroDocumento", "1020304050");
    }

    @Test
    void vocabulario() {
        VocabularioPqrsf v = new VocabularioPqrsf(List.of("queja", "petición", "peticiÃ³n", "pqrs"));
        assertThat(v.buscar("Envío dos QUEJAS y una peticion").encontradas()).containsExactly("queja", "petición");
        assertThat(v.buscar("Dejó de quejarse. Reunión de repeticiones").encontradas()).isEmpty();
        assertThat(v.buscar("petición, queja").tipo()).isEqualTo("(Q) Queja");
        assertThat(v.buscar("pqrs").tipo()).isNull();
    }

    /** Correo de una aseguradora: negrita con asteriscos y el documento partido en dos renglones. */
    @Test
    void leeElTrasladoDeUnaAseguradora() {
        Map<String, String> d = FormularioPqrsf.leerTexto("""
                presente
                Petición, Queja, Reclamo o Sugerencia presentada por nuestro usuario común:

                *Datos del Caso*

                Radicado el:                        24/11/2026
                *Usuario Afectado:             ** ROSA LIMA DIAZ **C.C:
                43111222*
                Tipo de Plan:                       FAMILIAR

                *Queja - RIESGO SIMPLE* (72 horas para respuesta)

                *Reclamo:*
                Usuaria en sala manifiesta inconformidad y desea dar continuidad con la pqr 618-00070997
                """);
        assertThat(d).containsOnly(Map.entry("pacPrimerNombre", "ROSA"), Map.entry("pacPrimerApellido", "LIMA"), Map.entry("pacSegundoApellido", "DIAZ"),
                Map.entry("pacTipoDocumento", "Cedula Ciudadanía"), Map.entry("pacNumeroDocumento", "43111222"), Map.entry("tipoPeticion", "(Q) Queja"));
    }

    /** La misma información en la tabla de un PDF, sin dos puntos. */
    @Test
    void leeUnaTablaSinDosPuntos() {
        Map<String, String> d = FormularioPqrsf.leerTexto("""
                Datos del Caso
                Campo Información Registrada
                Radicado el 24/11/2026
                Usuario Afectado ROSA LIMA DIAZ
                Documento de Identidad C.C: 43111222
                Tipo de Plan FAMILIAR
                Teléfono de contacto 300 111 22 33
                Dirección Calle 10 # 20-30 apto 401
                EPS Sanitas
                Régimen Contributivo
                Tipo de población Adulto mayor
                Clasificación: Queja - RIESGO SIMPLE (72 horas para respuesta)
                Reclamo
                Usuaria en sala manifiesta inconformidad.
                Paciente refiere que no le entregan el medicamento
                Firma / Área Responsable
                """);
        assertThat(d).containsEntry("pacPrimerNombre", "ROSA").containsEntry("pacPrimerApellido", "LIMA").containsEntry("pacNumeroDocumento", "43111222")
                .containsEntry("pacTelefono", "+57 3001112233").containsEntry("pacDireccion", "Calle 10 # 20-30 apto 401")
                .containsEntry("pacEntidad", "Sanitas").containsEntry("pacRegimen", "Régimen Contributivo").containsEntry("pacPoblacion", "Adulto Mayor")
                .containsEntry("tipoPeticion", "(Q) Queja").doesNotContainKeys("famPrimerNombre", "famTelefono");
    }

    @Test
    void separaLosDatosDelPacienteYDelFamiliar() {
        Map<String, String> d = FormularioPqrsf.leerTexto("""
                Paciente: Luis Rojas Mora  Documento: CC 1020304050  EPS: Nueva EPS
                Acudiente: Marta Rojas Lima
                Cédula: 43111222
                Celular: 3001112233
                Dirección:
                Carrera 5 # 6-07
                """);
        assertThat(d).containsEntry("pacPrimerNombre", "Luis").containsEntry("pacNumeroDocumento", "1020304050").containsEntry("pacEntidad", "Nueva EPS")
                .containsEntry("famPrimerNombre", "Marta").containsEntry("famNumeroDocumento", "43111222").containsEntry("famTelefono", "+57 3001112233")
                .containsEntry("famDireccion", "Carrera 5 # 6-07").doesNotContainKeys("pacTelefono", "pacDireccion");
    }

    @Test
    void leeLosDatosDentroDeUnaFrase() {
        Map<String, String> d = FormularioPqrsf.leerTexto("Yo, Marta Rojas Lima, identificada con cédula de ciudadanía No. 43.111.222, reclamo por mi papá "
                + "LUIS ROJAS MORA con C.C. 1.020.304.050, afiliado a la EPS Sanitas. Paciente en cama, sin atención.");
        assertThat(d).containsEntry("famPrimerNombre", "Marta").containsEntry("famNumeroDocumento", "43111222")
                .containsEntry("pacPrimerNombre", "LUIS").containsEntry("pacNumeroDocumento", "1020304050").containsEntry("pacEntidad", "Sanitas");
    }

    @Test
    void noInventaDatosDeUnaFraseCorriente() {
        assertThat(FormularioPqrsf.leerTexto("PACIENTE EN CAMA SIN ATENCION\nContacto con la enfermera fue malo\nResidencia en mal estado\n"
                + "Usuaria Molesta por la demora\nFamiliar indica que nadie contesta\nEntidad que no responde\nRadicado 618-00070997")).isEmpty();
    }
}
