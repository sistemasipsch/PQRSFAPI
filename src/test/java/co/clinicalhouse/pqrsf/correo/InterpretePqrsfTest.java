package co.clinicalhouse.pqrsf.correo;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Correos y cartas escritos como escribe la gente: sin etiquetas, en desorden o con los datos a medias. Todo es inventado. */
class InterpretePqrsfTest {

    private static Map<String, String> leer(String remitente, String nombre, String mensaje, String... cartas) {
        Map<String, String> datos = new LinkedHashMap<>();
        for (String c : cartas) FormularioPqrsf.leerTexto(c).forEach(datos::putIfAbsent);
        FormularioPqrsf.leerTexto(mensaje).forEach(datos::putIfAbsent);
        InterpretePqrsf.completar(datos, mensaje, List.of(cartas), remitente, nombre);
        return datos;
    }

    private static void tiene(Map<String, String> d, String... pares) {
        for (int i = 0; i < pares.length; i += 2) assertThat(d.getOrDefault(pares[i], "-")).as(pares[i] + " en " + d).isEqualToIgnoringCase(pares[i + 1]);
    }

    @Test
    void quienEscribeEsElPacienteSiNoMencionaAOtraPersona() {
        Map<String, String> d = leer("marta@x.co", "marta rojas", """
                buenas tardes mi nombre es marta rojas lima con cedula 43111222, vivo en la calle 5 # 3-20 barrio la libertad, cucuta
                hace dos meses pedi una cita con ortopedia y no me la han dado, soy de la nueva eps regimen subsidiado y tengo 67 años
                mi celular es 300 111 22 33
                """);
        for (String q : List.of("fam", "pac")) {
            tiene(d, q + "PrimerNombre", "marta", q + "PrimerApellido", "rojas", q + "SegundoApellido", "lima", q + "NumeroDocumento", "43111222",
                    q + "TipoDocumento", "Cedula Ciudadanía", q + "Telefono", "+57 3001112233");
            assertThat(d.get(q + "Direccion")).containsIgnoringCase("calle 5 # 3-20 barrio la libertad");
        }
        tiene(d, "pacEntidad", "Nueva EPS", "pacRegimen", "Régimen Subsidiado", "pacPoblacion", "Adulto Mayor", "pacEmail", "marta@x.co");
    }

    @Test
    void hijaQueEscribePorSuMama() {
        Map<String, String> d = leer("marta@x.co", "Marta R", """
                Señores Clinical House
                Escribo por mi mamá rosa lima diaz, ella tiene 81 años y está en silla de ruedas. La enfermera no volvió.
                La cédula de ella es 37.222.333 y es de Sanitas. Mi cédula es 43111222.
                Cordialmente,
                Marta Rojas Lima
                Cel. 3001112233
                Cra 7 No. 12-45 apto 301
                """);
        tiene(d, "pacPrimerNombre", "rosa", "pacPrimerApellido", "lima", "pacSegundoApellido", "diaz", "pacNumeroDocumento", "37222333",
                "pacEntidad", "Sanitas", "pacPoblacion", "Movilidad reducida", "famPrimerNombre", "Marta", "famPrimerApellido", "Rojas",
                "famNumeroDocumento", "43111222", "famTelefono", "+57 3001112233", "famDireccion", "Cra 7 No. 12-45 apto 301");
        assertThat(d).doesNotContainKeys("pacTelefono", "pacDireccion", "pacEmail");
    }

    @Test
    void nombresYApellidosEnCasillasSeparadas() {
        Map<String, String> d = leer("marta@x.co", "Marta Rojas", "adjunto", """
                DATOS DEL PACIENTE
                Nombres: Ana María
                Apellidos: Pérez Gómez
                Tipo de documento: TI
                Número de documento: 1090111222
                Fecha de nacimiento: 05/03/2013
                Entidad: Coosalud
                DATOS DEL ACUDIENTE
                Nombres: Marta
                Apellidos: Rojas Lima
                Teléfono: 3001112233
                """);
        tiene(d, "pacPrimerNombre", "Ana", "pacSegundoNombre", "María", "pacPrimerApellido", "Pérez", "pacSegundoApellido", "Gómez",
                "pacTipoDocumento", "Tarjeta de Identidad", "pacNumeroDocumento", "1090111222", "pacPoblacion", "Adolescentes",
                "famPrimerNombre", "Marta", "famPrimerApellido", "Rojas", "famSegundoApellido", "Lima", "famTelefono", "+57 3001112233");
    }

    @Test
    void apellidosPrimero() {
        tiene(leer("a@x.co", null, "", "Apellidos y nombres: PEREZ GOMEZ ANA MARIA\nCC 1090111222"),
                "pacPrimerNombre", "ANA", "pacSegundoNombre", "MARIA", "pacPrimerApellido", "PEREZ", "pacSegundoApellido", "GOMEZ");
        tiene(leer("a@x.co", null, "", "Paciente: PEREZ GOMEZ ANA MARIA"), "pacPrimerNombre", "ANA", "pacPrimerApellido", "PEREZ");
        tiene(leer("a@x.co", null, "", "Paciente: Ana María Pérez"), "pacPrimerNombre", "Ana", "pacSegundoNombre", "María", "pacPrimerApellido", "Pérez");
    }

    @Test
    void tablaConLosTitulosArriba() {
        String[] igual = {"pacPrimerNombre", "LUIS", "pacPrimerApellido", "MORA", "pacNumeroDocumento", "88111222", "pacTelefono", "+57 3154445566", "pacEntidad", "Sanitas"};
        tiene(leer("a@x.co", null, "", "Nombre del paciente Documento Teléfono EPS\nLUIS MORA CC 88111222 315 444 5566 Sanitas"), igual);
        tiene(leer("a@x.co", null, "", "Nombre del paciente\nDocumento\nTeléfono\nEPS\nLUIS MORA\nCC 88111222\n315 444 5566\nSanitas"), igual);
    }

    @Test
    void cartaDeUnaEps() {
        Map<String, String> d = leer("pqr@epssanitas.com", "PQR Sanitas EPS", "Buen día, remitimos queja del usuario en común.", """
                Se recibe queja de la usuaria CARMEN ELENA SUAREZ PEÑA identificada con CC 60333444, régimen contributivo, quien reside en
                Avenida 4 # 10-55 barrio El Centro, teléfono 3124445566, por demora en la entrega de insumos.
                Cordialmente,
                Pedro Ruiz Mora
                Coordinador PQR
                """);
        for (String q : List.of("fam", "pac")) {
            tiene(d, q + "PrimerNombre", "CARMEN", q + "SegundoNombre", "ELENA", q + "PrimerApellido", "SUAREZ", q + "SegundoApellido", "PEÑA",
                    q + "NumeroDocumento", "60333444", q + "Telefono", "+57 3124445566");
        }
        assertThat(d.get("pacDireccion")).contains("Avenida 4 # 10-55");
        tiene(d, "pacEntidad", "Sanitas", "pacRegimen", "Régimen Contributivo");
        assertThat(d).doesNotContainKey("pacEmail");
    }

    @Test
    void todoEnMayusculas() {
        Map<String, String> d = leer("j@x.co", "Jorge", """
                BUENOS DIAS YO JORGE IVAN MORA RUIZ CON CC. 88111222 QUIERO PONER UNA QUEJA PORQUE A MI ESPOSA LUZ DARY PEÑA NO LE HAN HECHO LA TERAPIA
                LA EPS NO ME RESPONDE. TEL 3154445566
                """);
        tiene(d, "famPrimerNombre", "JORGE", "famSegundoNombre", "IVAN", "famPrimerApellido", "MORA", "famNumeroDocumento", "88111222", "famTelefono", "+57 3154445566",
                "pacPrimerNombre", "LUZ", "pacSegundoNombre", "DARY", "pacPrimerApellido", "PEÑA");
        assertThat(d).doesNotContainKeys("pacEntidad", "pacNumeroDocumento", "pacTelefono");
    }

    @Test
    void noInventaElPacienteSiHablaDeOtraPersonaSinNombrarla() {
        Map<String, String> d = leer("m@x.co", "Marta Rojas", "A mi papá lo trataron mal en la terapia. Llevamos 3 años con ustedes. Mi tel 3001112233");
        tiene(d, "famPrimerNombre", "Marta", "famTelefono", "+57 3001112233");
        assertThat(d).doesNotContainKeys("pacPrimerNombre", "pacTelefono", "pacPoblacion", "pacEntidad");
    }

    @Test
    void laDescripcionEsElRelatoYNoLaTabla() {
        Map<String, String> d = leer("a@x.co", null, "Adjunto", """
                Paciente: Luis Mora Ruiz
                Descripción de los hechos:
                El auxiliar llegó dos horas tarde el martes
                y no realizó la curación completa.
                Teléfono: 3154445566
                """);
        tiene(d, "descripcionPeticion", "El auxiliar llegó dos horas tarde el martes\ny no realizó la curación completa.");
    }

    // ------------------------------------------------- Segunda ronda: más desordenados

    @Test
    void mensajeDeCelularSinPuntuacion() {
        Map<String, String> d = leer("lucho@x.co", "lucho", "hola soy luis alberto mora cc 88111222 mi hijo juan david mora peña de 9 años ti 1090111222 tiene coosalud y le cancelaron la terapia vivimos en la mz 5 casa 12 barrio aeropuerto cel 3154445566");
        tiene(d, "famPrimerNombre", "luis", "famSegundoNombre", "alberto", "famPrimerApellido", "mora", "famNumeroDocumento", "88111222", "famTelefono", "+57 3154445566",
                "pacPrimerNombre", "juan", "pacSegundoNombre", "david", "pacPrimerApellido", "mora", "pacSegundoApellido", "peña", "pacNumeroDocumento", "1090111222",
                "pacTipoDocumento", "Tarjeta de Identidad", "pacPoblacion", "Niños(as)", "pacEntidad", "Coosalud");
        assertThat(d.get("pacDireccion")).containsIgnoringCase("mz 5 casa 12");
        assertThat(d.get("famDireccion")).containsIgnoringCase("mz 5 casa 12");
    }

    @Test
    void derechoDePeticion() {
        Map<String, String> d = leer("rosa@x.co", "Rosa Lima", "Buenas tardes, adjunto derecho de petición.", """
                Cúcuta, 20 de diciembre de 2026
                Señores
                IPS CLINICAL HOUSE
                Avenida 1 # 13-20
                Ciudad
                Asunto: Derecho de petición
                Yo, ROSA ELENA LIMA DÍAZ, mayor de edad, identificada con la cédula de ciudadanía número 37.222.333 expedida en Cúcuta, actuando en nombre propio,
                respetuosamente solicito copia de mi historia clínica completa.
                HECHOS
                Fui atendida en mi domicilio durante tres meses y no me han entregado los registros.
                NOTIFICACIONES
                Recibo respuesta en la Calle 22 No. 4-15 barrio Blanco, al celular 310 555 66 77 o al correo rosa@x.co
                Atentamente,
                ROSA ELENA LIMA DÍAZ
                C.C. 37.222.333 de Cúcuta
                """);
        for (String q : List.of("fam", "pac")) tiene(d, q + "PrimerNombre", "ROSA", q + "SegundoNombre", "ELENA", q + "PrimerApellido", "LIMA", q + "SegundoApellido", "DÍAZ",
                q + "NumeroDocumento", "37222333", q + "TipoDocumento", "Cedula Ciudadanía", q + "Telefono", "+57 3105556677");
        assertThat(d.get("pacDireccion")).startsWith("Calle 22 No. 4-15");
    }

    @Test
    void correoReenviadoPorLaSupersalud() {
        Map<String, String> d = leer("notificaciones@supersalud.gov.co", "Supersalud", "Se traslada PQRD para su gestión.", """
                PQRD No. 20262100012345
                Afectado
                Nombre: JOSE DEL CARMEN SUAREZ
                Identificación: CC - 5444333
                Edad: 74
                Teléfonos: 6075712233 - 3124445566
                Dirección: KDX 12 vereda El Carmen
                Asegurador: NUEVA EPS S.A.
                Régimen: SUBSIDIADO
                Peticionario
                Nombre: ANA SUAREZ RUIZ
                Identificación: CC - 60333444
                Descripción:
                La usuaria refiere que a su padre no le asignan el médico domiciliario desde hace un mes.
                """);
        tiene(d, "pacPrimerNombre", "JOSE", "pacNumeroDocumento", "5444333", "pacTipoDocumento", "Cedula Ciudadanía", "pacTelefono", "+57 6075712233",
                "pacRegimen", "Régimen Subsidiado", "pacPoblacion", "Adulto Mayor", "famPrimerNombre", "ANA", "famPrimerApellido", "SUAREZ", "famNumeroDocumento", "60333444");
        assertThat(d.get("pacEntidad")).containsIgnoringCase("nueva eps");
        assertThat(d.get("pacDireccion")).contains("vereda El Carmen");
        assertThat(d.get("descripcionPeticion")).startsWith("La usuaria refiere");
    }

    @Test
    void tresPersonasNoSeMezclan() {
        Map<String, String> d = leer("p@x.co", "Paola Ruiz", """
                Buenas noches. La enfermera Carmen Soto trató mal a mi abuelo Pedro Ruiz Mora, C.C. 5444333.
                Mi hermana Ana Ruiz también lo vio. Exijo respuesta. Gracias
                Paola Ruiz
                3105556677
                """);
        tiene(d, "pacPrimerNombre", "Pedro", "pacPrimerApellido", "Ruiz", "pacSegundoApellido", "Mora", "pacNumeroDocumento", "5444333",
                "famPrimerNombre", "Paola", "famPrimerApellido", "Ruiz", "famTelefono", "+57 3105556677");
        assertThat(d).doesNotContainKeys("famNumeroDocumento", "pacTelefono");
    }

    @Test
    void autorizacionDeServicios() {
        tiene(leer("a@x.co", null, "", """
                Apellidos: LIMA DIAZ          Nombres: ROSA ELENA
                Tipo Doc: CC   No. Documento: 37222333   Fecha Nac: 12/04/1950
                EPS: COOSALUD   Régimen: Contributivo   Tel: 3105556677
                Dir: CALLE 22 4-15 BLANCO
                """), "pacPrimerNombre", "ROSA", "pacSegundoNombre", "ELENA", "pacPrimerApellido", "LIMA", "pacSegundoApellido", "DIAZ", "pacNumeroDocumento", "37222333",
                "pacTipoDocumento", "Cedula Ciudadanía", "pacPoblacion", "Adulto Mayor", "pacRegimen", "Régimen Contributivo", "pacTelefono", "+57 3105556677",
                "pacDireccion", "CALLE 22 4-15 BLANCO");
    }

    @Test
    void noConfundeOtrosNumerosConDatos() {
        Map<String, String> d = leer("m@x.co", "Marta Rojas", "Me facturaron 1.250.000 pesos por la terapia, factura 88112233 del 12/11/2026. Mi autorización es la 7788990011. Espero respuesta en 15 días.");
        assertThat(d).doesNotContainKeys("pacNumeroDocumento", "famNumeroDocumento", "pacTelefono", "pacDireccion", "pacPoblacion", "pacEntidad", "pacRegimen");
        tiene(d, "pacPrimerNombre", "Marta");
    }

    /** Traslado de una aseguradora con dos secciones y casillas «No informado». */
    @Test
    void seccionDelFamiliarYDatosNoInformados() {
        Map<String, String> d = leer("marta@x.co", "Marta", "Adjunto", """
                Datos del Paciente
                Campo Información Registrada
                Primer nombre ROSA
                Primer apellido LIMA
                Segundo apellido DIAZ
                Tipo de documento Cedula Ciudadanía
                Número de documento 43111222
                Teléfono No informado
                EPS o entidad No informado
                Régimen No informado
                Tipo de población No informado
                Familiar o quien radica
                Campo Información Registrada
                Primer nombre Marta
                Primer apellido Rojas
                Número de documento No informado
                Reclamo
                Usuaria en sala manifiesta inconformidad y desea continuar.
                """);
        tiene(d, "pacPrimerNombre", "ROSA", "pacPrimerApellido", "LIMA", "pacNumeroDocumento", "43111222", "famPrimerNombre", "Marta", "famPrimerApellido", "Rojas",
                "descripcionPeticion", "Usuaria en sala manifiesta inconformidad y desea continuar.");
        assertThat(d).doesNotContainKeys("pacEntidad", "pacTelefono", "pacRegimen", "pacPoblacion", "famNumeroDocumento", "pacEmail");
    }

    @Test
    void firmaAlFinalDeLaMismaLinea() {
        tiene(leer("a@x.co", "Andres", "Mi papá se llama Hernando Castro Villamizar, tiene 78 años y es de Coosalud. Su cédula es 13.222.111, viven en la Av 6 # 8-20 barrio Sevilla. Andrés Castro"),
                "pacPrimerNombre", "Hernando", "pacNumeroDocumento", "13222111", "pacDireccion", "Av 6 # 8-20 barrio Sevilla", "famPrimerNombre", "Andrés", "famPrimerApellido", "Castro");
        tiene(leer("a@x.co", "Yuli Peña", "La terapeuta de mi niña Sofia Peña Rios, registro civil 1092333444, no volvio. att yuli peña cc 1090555666 tel 3118889900"),
                "pacPrimerNombre", "Sofia", "pacNumeroDocumento", "1092333444", "famNumeroDocumento", "1090555666", "famTelefono", "+57 3118889900");
    }

    @Test
    void pacienteFallecidoYDosDocumentos() {
        Map<String, String> d = leer("a@x.co", "Pilar Mora", "Solicito la historia clínica de mi difunto esposo Ramón Antonio Vega Duarte quien en vida se identificó con CC 5.111.222. "
                + "Yo soy Pilar Mora con cédula 37444555 y vivo en Calle 14 # 2-30 Barrio El Llano, tel 3012223344.");
        tiene(d, "pacPrimerNombre", "Ramón", "pacPrimerApellido", "Vega", "pacNumeroDocumento", "5111222", "famNumeroDocumento", "37444555", "famTelefono", "+57 3012223344");
        assertThat(d.get("famDireccion")).startsWith("Calle 14 # 2-30");
        assertThat(d).doesNotContainKeys("pacDireccion", "pacTelefono", "pacEmail");
    }

    @Test
    void nombreEnMinusculasSeguidoDeLaEps() {
        Map<String, String> d = leer("a@x.co", "Jose Gomez", "me dejaron el brazo morado soy jose gomez de sanitas tengo 45 años cc 88555444 calle 11an # 5-60 los patios");
        tiene(d, "pacPrimerNombre", "jose", "pacPrimerApellido", "gomez", "pacEntidad", "Sanitas", "pacPoblacion", "Ninguno", "pacDireccion", "calle 11an # 5-60, los patios");
        assertThat(d).doesNotContainKey("pacSegundoApellido");
    }

    @Test
    void otrasFormasDeNombrarAlPaciente() {
        tiene(leer("a@x.co", "Milena", "Mi suegra Teresa Jaimes Vda de Ortiz de 83 años, cedula 27.111.333. Milena Ortiz"), "pacPrimerNombre", "Teresa", "pacPrimerApellido", "Jaimes",
                "pacNumeroDocumento", "27111333", "pacPoblacion", "Adulto Mayor", "famPrimerApellido", "Ortiz");
        Map<String, String> d = leer("a@x.co", "Pedro", "A mi me cobraron la terapia, yo soy del sisben. Pedro Nel Quintero cedula 5.444.111 celular 314-222-1100 vereda San Pedro");
        for (String q : List.of("fam", "pac")) tiene(d, q + "PrimerNombre", "Pedro", q + "SegundoNombre", "Nel", q + "PrimerApellido", "Quintero", q + "NumeroDocumento", "5444111",
                q + "Telefono", "+57 3142221100");
        tiene(leer("auditoria@nuevaeps.com.co", "Auditoria NUEVA EPS", "Remito caso", "Usuario: 13444555 - QUINTERO MANTILLA PEDRO NEL\nContacto: 3142221100"),
                "pacPrimerNombre", "PEDRO", "pacSegundoNombre", "NEL", "pacPrimerApellido", "QUINTERO", "pacNumeroDocumento", "13444555", "pacEntidad", "Nueva EPS");
        tiene(leer("a@x.co", "Hilda Rangel", "Mi bebé de 8 meses Emiliano Rangel no fue atendido. RC 1092888777. Hilda Rangel CC 1090222333"), "pacPrimerNombre", "Emiliano",
                "pacNumeroDocumento", "1092888777", "pacPoblacion", "Lactantes", "famNumeroDocumento", "1090222333");
    }

    @Test
    void terceraRonda() {
        tiene(leer("a@x.co", "Sandra Leal", "Escribo en nombre de mi vecino don Alirio Pabón Cáceres, vive solo en la Calle 3 # 4-50 barrio Loma de Bolívar. Tiene cédula 5.777.888. Sandra Leal 3004445566"),
                "pacPrimerNombre", "Alirio", "pacPrimerApellido", "Pabón", "pacNumeroDocumento", "5777888", "pacDireccion", "Calle 3 # 4-50 barrio Loma de Bolívar", "famTelefono", "+57 3004445566");
        Map<String, String> d = leer("a@x.co", "Julian", "NECESITO CITA PARA MI HIJA VALERY SOFIA LEAL MONCADA TI 1091222333 TIENE 13 AÑOS MI NUMERO 3009990011 JULIAN LEAL");
        tiene(d, "pacPrimerNombre", "VALERY", "pacSegundoNombre", "SOFIA", "pacPrimerApellido", "LEAL", "pacSegundoApellido", "MONCADA", "pacNumeroDocumento", "1091222333",
                "famPrimerNombre", "JULIAN", "famPrimerApellido", "LEAL", "famTelefono", "+57 3009990011");
        d = leer("a@x.co", "Rocio", "Le reenvío lo del señor Ciro Antonio Bayona. La dirección es carrera 12 # 9-45 y su celular 3151112233.");
        tiene(d, "pacPrimerNombre", "Ciro", "pacSegundoNombre", "Antonio", "pacPrimerApellido", "Bayona", "pacTelefono", "+57 3151112233");
        assertThat(d).doesNotContainKey("famTelefono");
    }

    /** Un dígito de más o de menos es otra persona: la edad o el teléfono de al lado no se pegan a la cédula. */
    @Test
    void elDocumentoNoSeUneConOtrosNumeros() {
        for (String cola : List.of(", 90 años", " 90 años", ", 3001112233", " 300 111 2233", " tel 3001112233", ". 12 de mayo", "")) {
            for (String n : List.of("27.123.123", "27123123", "27 123 123", "27,123,123", "1.090.123.123", "1090123123", "5.123.123")) {
                assertThat(FormularioPqrsf.leerTexto("La paciente Ana Ramírez con CC " + n + cola).get("pacNumeroDocumento")).as(n + cola).isEqualTo(n.replaceAll("\\D", ""));
                assertThat(FormularioPqrsf.leerTexto("Documento: " + n + cola).get("pacNumeroDocumento")).as("Documento: " + n + cola).isEqualTo(n.replaceAll("\\D", ""));
            }
        }
    }

    @Test
    void nombrePocoComunEnMinusculas() {
        tiene(leer("a@x.co", "Ever", "mi esposa keidy tatiana solano perez ppt 5123456 esta embarazada y no le dan la cita. ever ruiz ppt 4987654 cel 3227778899"),
                "pacPrimerNombre", "keidy", "pacSegundoNombre", "tatiana", "pacPrimerApellido", "solano", "pacSegundoApellido", "perez", "pacNumeroDocumento", "5123456",
                "pacPoblacion", "Mujer gestante", "famPrimerNombre", "ever", "famPrimerApellido", "ruiz", "famSegundoApellido", "-", "famNumeroDocumento", "4987654", "famTelefono", "+57 3227778899");
    }

    /** Correos escritos de maneras que el sistema no había visto. */
    @Test
    void cadaDatoQuedaConSuDueno() {
        assertThat(nuevo("yuli", "buenas tardes mi hijo de 5 años matias gomez rc 1092111222 tiene cita y la cancelan. soy la mama yuliana gomez perez cc 1090333444 cel 320 555 66 77"))
                .containsEntry("pacPrimerNombre", "Matias").containsEntry("pacNumeroDocumento", "1092111222")
                .containsEntry("famPrimerNombre", "Yuliana").containsEntry("famPrimerApellido", "Gomez").containsEntry("famNumeroDocumento", "1090333444");
        assertThat(nuevo("Ana Milena Torres", "Quiero felicitar a la enfermera Claudia Ramírez por el trato que le dio a mi esposo Hernán Darío Vega, CC 5.444.333."))
                .containsEntry("pacPrimerNombre", "Hernán").containsEntry("pacSegundoNombre", "Darío").containsEntry("pacPrimerApellido", "Vega");
        assertThat(nuevo("Pedro R", "Soy el paciente. Me llamo Pedro Antonio Rincón Díaz, tengo 67 años, mi documento es el 13.888.999, soy de Compensar. vivo en Los Patios, carrera 3 No. 12-08"))
                .containsEntry("pacPrimerNombre", "Pedro").containsEntry("pacPrimerApellido", "Rincón").containsEntry("pacNumeroDocumento", "13888999")
                .containsEntry("pacPoblacion", "Adulto Mayor").containsEntry("pacDireccion", "carrera 3 No. 12-08");
        assertThat(nuevo("Diana", "Mi abuelita Rosalba Niño de Parra (CC 27888111) es adulto mayor. Atte. Diana Parra, nieta, 3123334455"))
                .containsEntry("pacPrimerNombre", "Rosalba").containsEntry("pacPrimerApellido", "Niño").containsEntry("famPrimerApellido", "Parra");
        assertThat(nuevo("Juan Camilo Ospina Mejía", "Buen día, venezolano con PPT 5123456, mi esposa Yorgelis Pérez PPT 5654321 necesita la autorización."))
                .containsEntry("pacNumeroDocumento", "5654321").containsEntry("famNumeroDocumento", "5123456");
        assertThat(nuevo("Luis", "Paciente: MARIA ORTIZ\nCC: 27.555.666\nEPS: Nueva EPS - Subsidiado")).containsEntry("pacEntidad", "Nueva EPS")
                .containsEntry("pacRegimen", "Régimen Subsidiado");
    }

    private static java.util.Map<String, String> nuevo(String nombre, String mensaje) {
        java.util.Map<String, String> d = new java.util.LinkedHashMap<>(FormularioPqrsf.leerTexto(mensaje));
        InterpretePqrsf.completar(d, mensaje, java.util.List.of(), "alguien@prueba.co", nombre);
        return d;
    }

    /** La misma carta: pegada, como la manda Gmail (cortada a 72 letras y con *negritas*), con otros anchos y en Word. */
    @Test
    void laCartaNumeradaSeLeeCompletaComoSeaQueLlegue() throws Exception {
        String carta = new String(FormularioPqrsfTest.recurso("carta-numerada.txt"), java.nio.charset.StandardCharsets.UTF_8).replace("\r", "");
        Map<String, String> formas = new LinkedHashMap<>();
        formas.put("pegada", carta);
        formas.put("sin renglones en blanco", carta.replace("\n\n", "\n"));
        String negritas = carta.replaceAll("(?m)^([^\\n:]{3,45}:)(?= )", "*$1*");
        for (int ancho = 66; ancho <= 78; ancho++) formas.put("cortada a " + ancho, cortar(negritas, ancho));
        formas.put("cortada a 100", cortar(carta, 100));
        formas.put("cortada y con sangría", cortar(negritas, 69).replaceAll("(?m)^(?=\\S)", "   "));
        // Así llega de Gmail una lista con viñetas
        formas.put("con viñetas de Gmail", cortar(negritas, 72).replaceAll("(?m)^(\\*)", "   -\n\n   $1"));
        StringBuilder word = new StringBuilder();
        for (String l : carta.split("\n")) word.append(FormularioPqrsfTest.p(l));
        formas.put("en Word", RadicacionCorreoService.comoTexto(LectorAnexos.leer("c.docx", FormularioPqrsfTest.word(word.toString()))));

        for (var f : formas.entrySet()) {
            Map<String, String> d = leer("laura@prueba.co", "Laura", f.getValue());
            assertThat(d).as(f.getKey())
                    .containsEntry("pacPrimerNombre", "Andrés").containsEntry("pacSegundoApellido", "Torres")
                    .containsEntry("pacTipoDocumento", "Cedula Ciudadanía").containsEntry("pacNumeroDocumento", "1090458712")
                    .containsEntry("pacTelefono", "+57 3124567890").containsEntry("pacEmail", "andres.mendoza.ficticio@correo.com")
                    .containsEntry("pacEntidad", "Nueva EPS").containsEntry("pacRegimen", "Régimen Contributivo").containsEntry("pacPoblacion", "Ninguno")
                    .containsEntry("pacDireccion", "Calle 15 # 4E-28, Barrio Los Caobos, Cúcuta, Norte de Santander")
                    .containsEntry("famPrimerNombre", "Laura").containsEntry("famPrimerApellido", "Ríos").containsEntry("famSegundoApellido", "Paredes")
                    .containsEntry("famTipoDocumento", "Cedula Ciudadanía").containsEntry("famNumeroDocumento", "1090612345")
                    .containsEntry("famTelefono", "+57 3159876543").containsEntry("respCorreo", "laura.rios.ficticio@correo.com")
                    .containsEntry("famDireccion", "Calle 15 # 4E-28, Barrio Los Caobos, Cúcuta, Norte de Santander");
        }
    }

    private static String cortar(String texto, int ancho) {
        StringBuilder r = new StringBuilder();
        for (String linea : texto.split("\n", -1)) {
            int van = 0;
            for (String palabra : linea.split(" ")) {
                if (van > 0 && van + 1 + palabra.length() > ancho) {
                    r.append('\n');
                    van = 0;
                } else if (van > 0) {
                    r.append(' ');
                    van++;
                }
                r.append(palabra);
                van += palabra.length();
            }
            r.append('\n');
        }
        return r.toString();
    }

    @Test
    void hijoQueViveConElPacienteEnLaMismaDireccion() {
        Map<String, String> d = leer("jorge@prueba.co", "Jorge", """
                Buenos días, escribo porque necesito poner una queja bien seria. Mi nombre es Jorge Iván Ramírez Castro, mi cédula es 1.090.333.888 y vivo en la
                Calle 8 # 2-15 del barrio El Llano aquí en Cúcuta, mi número para que me llamen es el 314 222 8899 y mi correo es jorge.ramirez.falso@correo.com.
                Resulta que el pasado martes 15 de diciembre de 2026 llevé a mi papá, que se llama Luis Eduardo Ramírez Peña, identificado con cédula de ciudadanía
                número 13.456.789, él tiene 72 años y vive conmigo en la misma dirección, pero si necesitan contactarlo directo el teléfono de él es 310 999 4455.
                """);
        tiene(d, "pacPrimerNombre", "Luis", "pacNumeroDocumento", "13456789", "pacDireccion", "Calle 8 # 2-15 del barrio El Llano, Cúcuta",
                "pacTelefono", "+57 3109994455", "pacPoblacion", "Adulto Mayor", "famPrimerNombre", "Jorge", "famNumeroDocumento", "1090333888",
                "famDireccion", "Calle 8 # 2-15 del barrio El Llano, Cúcuta", "famTelefono", "+57 3142228899", "respCorreo", "jorge.ramirez.falso@correo.com");
        assertThat(d).doesNotContainKeys("pacEmail", "pacEntidad");
    }

    @Test
    void cadaDireccionYTelefonoConSuDueno() {
        String inicio = "Mi nombre es Ana Gómez Ruiz, escribo por mi mamá Rosa Ruiz Díaz. ";
        // Cada una con su dirección y su teléfono
        tiene(leer("ana@prueba.co", "Ana", inicio + "Yo vivo en la calle 5 # 3-20 y ella vive en la carrera 9 # 10-11 barrio Aeropuerto. El celular de mi mamá es 3101112233 y el mío es 3204445566."),
                "famDireccion", "calle 5 # 3-20", "pacDireccion", "carrera 9 # 10-11 barrio Aeropuerto", "pacTelefono", "+57 3101112233", "famTelefono", "+57 3204445566");
        // La dirección se dice con la paciente, y viven juntas
        tiene(leer("ana@prueba.co", "Ana", inicio + "Ella vive conmigo en la avenida 4 # 8-30 barrio San Luis en Cúcuta. Mi teléfono es 3204445566."),
                "famDireccion", "avenida 4 # 8-30 barrio San Luis, Cúcuta", "pacDireccion", "avenida 4 # 8-30 barrio San Luis, Cúcuta", "famTelefono", "+57 3204445566");
        // No viven juntas: no se inventa
        Map<String, String> d = leer("ana@prueba.co", "Ana", inicio + "Vivo en la calle 5 # 3-20 pero ella no vive conmigo. Para llamarla a ella al 3101112233.");
        tiene(d, "famDireccion", "calle 5 # 3-20", "pacTelefono", "+57 3101112233");
        assertThat(d).doesNotContainKeys("pacDireccion", "famTelefono");
    }
}
