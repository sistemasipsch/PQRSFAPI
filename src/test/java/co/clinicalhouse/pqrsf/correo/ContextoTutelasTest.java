package co.clinicalhouse.pqrsf.correo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Entiende por el contexto si un correo es una tutela, sin importar quién lo envía: no basta con que diga «tutela», ni hace falta que venga del juzgado. */
class ContextoTutelasTest {

    private static final String JUEZ = "j01cm@cendoj.ramajudicial.gov.co";

    private static String tipo(String de, String asunto, String texto) {
        var l = ClasificadorTutelas.leer(ClasificadorTutelasTest.correo(de, null, asunto == null ? "" : asunto, texto.replace("|", "\n")), ClasificadorTutelasTest.TIPOS, false);
        return l.tipo() == null ? null : l.tipo().getNombre();
    }

    @ParameterizedTest(name = "[{index}] {0}: {1}")
    @CsvSource(delimiter = ';', value = {
            // Lo que reenvía jurídica, una sede o una secretaria desde un correo cualquiera
            "Tutela; Buenas tardes, adjunto para su trámite.; Acción de tutela",
            "URGENTE TUTELA María Pérez; Por favor responder hoy.; Acción de tutela",
            "Documento; Nos llegó una tutela del señor Pedro Gómez, por favor revisar.; Acción de tutela",
            "Para jurídica; Envío la acción de tutela que radicaron en la sede Caobos.; Acción de tutela",
            "Notificación; El Juzgado Tercero Civil Municipal admitió la tutela presentada por Ana Ruiz contra la IPS.; Acción de tutela",
            "Notificación; Se corre traslado de la tutela para que rindan informe en dos días.; Acción de tutela",
            "Auto admisorio; Accionante: Ana Ruiz|Accionado: Clinical House|Término: 24 horas; Acción de tutela",
            "Juzgado; El juez solicita que la IPS rinda informe sobre los hechos de la tutela.; Requerimiento del juez",
            "Desacato; Nos notificaron la apertura del incidente de desacato de Luis Mora.; Incidente de desacato",
            "Urgente; El juzgado abrió incidente de desacato contra el representante legal.; Incidente de desacato",
            "Fallo; Adjunto el fallo de tutela a favor de la señora Rosa Díaz.; Fallo de tutela",
            "Notificación; El juez tuteló los derechos de la paciente y ordenó entregar los medicamentos.; Fallo de tutela",
            "Sentencia; La sentencia de tutela de primera instancia concede el amparo solicitado.; Fallo de tutela",
            "Notificación; El juzgado ordenó vincular a Clinical House a la tutela contra la EPS.; Vinculación",
            "Impugnación; La EPS impugnó el fallo de tutela y se concedió la impugnación.; Impugnación",
            "Notificación; El juez decretó la medida provisional dentro de la tutela y ordena el servicio ya.; Medida provisional",
            // El ciudadano que ya la puso, o que la presenta en el mismo correo
            "Hola; Buenas, ya interpuse una acción de tutela contra ustedes en el juzgado quinto.; Acción de tutela",
            "Mi mamá; Puse una tutela la semana pasada y todavía no la atienden.; Acción de tutela",
            "Señor juez; Yo, Carlos Ruiz, presento acción de tutela contra Clinical House por vulnerar mi derecho a la salud.; Acción de tutela",
            "Incumplimiento; El juez falló la tutela a mi favor y ustedes no han cumplido.; Fallo de tutela",
            // Con errores de escritura
            "tutela; buenas les mando la tutela q pusieron contra la ips; Acción de tutela",
            "TUTELA!!; nos llego una accion de tutela con termino de 24 horas; Acción de tutela",
            // Escritas de otras maneras
            "RV: TUTELA 2026-00871; Compañeros, para lo de su competencia.; Acción de tutela",
            "Caso Luis; Doctora, el paciente Luis Mora entuteló a la IPS, el juzgado nos da un día para contestar la tutela.; Acción de tutela",
            "Favor contestar; Hay que contestar esta tutela antes de mañana.; Acción de tutela",
            "Notificación personal; Me permito notificarle el auto de fecha 12 de enero que admite la acción de tutela instaurada por Rosa Díaz.; Acción de tutela",
            "Incumplimiento de fallo; Señor juez, solicito abrir incidente de desacato porque la IPS no ha cumplido.; Incidente de desacato",
            "Sanción; El juzgado sancionó por desacato al gerente.; Incidente de desacato",
            "Derecho de amparo; El tribunal confirmó el fallo de tutela del 3 de marzo.; Fallo de tutela",
            "Información; La tutela que presentó mi hermana ya fue admitida.; Acción de tutela",
            "Soporte; Reenvío tutela de la señora Carmen para que jurídica responda.; Acción de tutela",
            "Buenos días; Les escribo porque gané la tutela y no me han entregado la cama.; Acción de tutela",
            "Notificación; Auto|admite la acción de|tutela de Ana Ruiz.; Acción de tutela",
            // Dice las dos cosas: manda que ya existe
            "Hola; Ya puse una tutela y si no cumplen voy a poner un desacato.; Acción de tutela"})
    void loQueSiEsUnaTutela(String asunto, String texto, String esperado) {
        assertThat(tipo("alguien@gmail.com", asunto, texto)).isEqualTo(esperado);
    }

    @ParameterizedTest(name = "[{index}] {0}: {1}")
    @CsvSource(delimiter = ';', value = {
            "Queja; Si no me responden voy a poner una tutela.",
            "Hola; Me veré obligada a interponer una acción de tutela.",
            "Cita; Pondré una tutela si no me asignan la terapia.",
            "Reclamo; De lo contrario acudiré a la acción de tutela y al desacato.",
            "Medicamentos; Me toca poner tutela para que me entreguen los medicamentos.",
            "Hola; Quiero interponer una tutela, ¿qué documentos necesito?",
            "Consulta; ¿Cómo pongo una tutela contra la EPS?",
            "Hola; No he puesto una tutela porque confío en ustedes.",
            "Queja; Esto no es una tutela, es una queja por el mal servicio.",
            "Petición; Para evitar una tutela les pido que respondan.",
            "Tutela; Los voy a entutelar si no traen el oxígeno.",
            "Aviso; Mi abogado me recomendó poner una tutela.",
            "Queja por mala atención; La enfermera nunca llegó.",
            "Petición; Solicito copia de la historia clínica de mi madre.",
            "Capacitación; Los invitamos al curso sobre acción de tutela en salud.",
            "Seminario de tutela y desacato; Inscripciones abiertas para el diplomado.",
            "Custodia; Tengo la tutela legal de mi sobrino y necesito su historia clínica.",
            "Cita juzgado; Necesito un certificado médico para presentarlo en el juzgado de familia.",
            "Factura; Adjunto la factura del mes. La fotocopiadora presenta un fallo.",
            "Informe; El auditor requiere el informe mensual de la sede.",
            // Escritos de otras maneras
            "Hola; Estoy cansada, les voy a meter una tutela y una queja en la Supersalud.",
            "Queja; Tendré que recurrir a la tutela si siguen así.",
            "Reclamo; O me traen el oxígeno o les pongo tutela.",
            "Queja; Vamos a tener que instaurar acción de tutela por la demora en las terapias.",
            "Hola; Estoy pensando en poner una tutela.",
            "Hola; Sería bueno no llegar a una tutela, por favor respondan.",
            "Queja; Si toca ir a tutela, vamos a tutela.",
            "Pregunta; ¿Ustedes ayudan a hacer tutelas?",
            "Derecho de petición; Presento derecho de petición. Según la Corte, la acción de tutela procede cuando no se responde a tiempo.",
            "Derecho de petición; Solicito respuesta de fondo. De no obtenerla presentaré acción de tutela.",
            "Queja; El fallo del equipo de oxígeno puso en riesgo a mi papá.",
            "Boletín; Nueva sentencia sobre servicios de salud: lo que debe saber.",
            "Reunión; El juez de paz nos invita a la jornada del barrio.",
            "Hoja de vida; Soy abogada, con experiencia en acciones de tutela y desacatos."})
    void loQueNoEsUnaTutela(String asunto, String texto) {
        assertThat(tipo("alguien@gmail.com", asunto, texto)).isNull();
    }

    @ParameterizedTest(name = "[{index}] {0}: {1}")
    @CsvSource(delimiter = ';', value = {
            // Las advertencias de siempre no cambian lo que es, aunque el correo sea corto
            "Oficio 12; Se notifica el auto admisorio de la tutela. El incumplimiento da lugar a incidente de desacato.; Acción de tutela",
            "Oficio 13; Se admite la acción de tutela. Rinda informe en un día, so pena de incurrir en desacato.; Acción de tutela",
            "Oficio 14; Se notifica el fallo de tutela. Contra esta decisión procede la impugnación dentro de los tres días siguientes.; Fallo de tutela",
            "Oficio 15; Se admite la tutela y se niega la medida provisional solicitada.; Acción de tutela",
            "Oficio 16; El despacho avoca conocimiento de la tutela de la referencia.; Acción de tutela",
            "Oficio 17; Previo a abrir incidente, se requiere el cumplimiento del fallo.; Incidente de desacato",
            "Oficio 18; Resuelve: tutelar el derecho fundamental a la salud de la accionante.; Fallo de tutela",
            "Oficio 20; Admitir la acción de tutela promovida por Ana Ruiz. Vincular a la EPS Sanitas. Requerir a las accionadas para que rindan informe.; Acción de tutela",
            "Oficio 21; Admitir la acción de tutela contra la EPS Sanitas. Vincular a la IPS Clinical House para que se pronuncie.; Vinculación",
            "Oficio 22; Admite tutela. Se decreta la medida provisional y se ordena el suministro inmediato de oxígeno.; Medida provisional",
            "Notificación tutela 2026-00345; Se notifica el fallo de tutela proferido el día de ayer.; Fallo de tutela",
            "Notificación tutela 2026-00345; Se concedió la impugnación presentada por la accionante.; Impugnación",
            "Oficio 19; Se requiere a la IPS para que en el término de un día allegue la historia clínica dentro de la tutela.; Requerimiento del juez"})
    void lasAdvertenciasNoCambianElTipo(String asunto, String texto, String esperado) {
        assertThat(tipo(JUEZ, asunto, texto)).isEqualTo(esperado);
    }

    private static CorreoEntrante con(String asunto, String texto, java.util.List<String> referencias, String archivo, String contenido) throws Exception {
        java.util.List<CorreoEntrante.Anexo> anexos = new java.util.ArrayList<>();
        if (archivo != null) {
            anexos.add(new CorreoEntrante.Anexo(archivo, "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    FormularioPqrsfTest.word(java.util.Arrays.stream(contenido.split("\\|")).map(FormularioPqrsfTest::p).collect(java.util.stream.Collectors.joining()))));
        }
        return new CorreoEntrante("<x>", "alguien@gmail.com", null, asunto, java.time.LocalDateTime.now(), referencias, false, texto, anexos, java.util.List.of());
    }

    @org.junit.jupiter.api.Test
    void tambienEntiendeLosAdjuntosYLasRespuestas() throws Exception {
        var auto = ClasificadorTutelas.leer(con("Documentos", "Para su trámite", java.util.List.of(), "auto.docx",
                "JUZGADO QUINTO CIVIL MUNICIPAL DE CÚCUTA|Accionante: Ana Ruiz Mora|Accionado: IPS Clinical House|Radicado: 2026-00345|Resuelve: admitir la acción de tutela. "
                        + "Conceder el término de dos (2) días para que rinda informe."), ClasificadorTutelasTest.TIPOS, false);
        assertThat(auto.tipo().getNombre()).isEqualTo("Acción de tutela");
        assertThat(auto.oficial()).isFalse();
        assertThat(auto.dato("accionante")).isEqualTo("Ana Ruiz Mora");
        assertThat(auto.dato("radicadoExterno")).isEqualTo("2026-00345");
        assertThat(auto.dato("entidad")).containsIgnoringCase("quinto civil municipal");
        assertThat(auto.plazo()).isEqualTo(2);
        // El nombre del archivo también dice qué es
        assertThat(ClasificadorTutelas.leer(con("Documentos", "Adjunto", java.util.List.of(), "TUTELA_ANA_RUIZ.docx", "Hoja 1"), ClasificadorTutelasTest.TIPOS, false).tipo().getNombre())
                .isEqualTo("Acción de tutela");
        // Un derecho de petición cita la tutela, pero no lo es
        assertThat(ClasificadorTutelas.leer(con("Documentos", "Adjunto mi solicitud", java.util.List.of(), "peticion.docx",
                "Derecho de petición|Solicito copia de la historia clínica.|La Corte ha dicho que la acción de tutela procede si no se responde. De lo contrario interpondré acción de tutela."),
                ClasificadorTutelasTest.TIPOS, false).tipo()).isNull();
        // En una respuesta, el asunto es del mensaje anterior
        assertThat(ClasificadorTutelas.leer(con("Re: Notificación tutela", "Recibido, muchas gracias.", java.util.List.of("<a@b>"), null, null), ClasificadorTutelasTest.TIPOS, false).tipo()).isNull();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = ';', value = {
            "Cumpla la orden en el término de 48 horas. Contra este fallo procede la impugnación en el término de tres días.; 48 HORAS",
            "Se le concede dos (2) días para rendir informe.; 2 DIAS_HABILES",
            "Se corre traslado por el término de un (01) día.; 1 DIAS_HABILES",
            "Deberá responder dentro de las veinticuatro (24) horas siguientes.; 24 HORAS",
            "El juez debe resolver en el término de diez días.; null"})
    void elTerminoEsElDeLaIps(String texto, String esperado) {
        var l = ClasificadorTutelas.leer(ClasificadorTutelasTest.correo(JUEZ, null, "Tutela", texto), ClasificadorTutelasTest.TIPOS, false);
        assertThat(l.plazo() == null ? "null" : l.plazo() + " " + l.unidad()).isEqualTo(esperado);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = ';', value = {
            "Radicado 54001410500220260034500", "Rad. 54001-41-05-002-2026-00345-00", "Rad: 54-001-41-05-002-2026-00345-00", "Proceso 54 001 41 05 002 2026 00345 00"})
    void elNumeroDelProcesoComoVenga(String texto) {
        var l = ClasificadorTutelas.leer(ClasificadorTutelasTest.correo(JUEZ, null, "Tutela", texto), ClasificadorTutelasTest.TIPOS, false);
        assertThat(l.dato("radicadoExterno")).isEqualTo("54001410500220260034500");
    }
}
