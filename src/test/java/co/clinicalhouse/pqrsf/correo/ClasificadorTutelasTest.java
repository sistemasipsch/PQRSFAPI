package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.model.TipoTutela;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Qué es cada correo de un juzgado o de un ente de control y qué datos trae, con los tipos con que arranca el catálogo. */
class ClasificadorTutelasTest {

    static final String PROCESO = "54001-41-05-002-2026-00345-00";

    @SuppressWarnings("unchecked")
    static final List<TipoTutela> TIPOS = (List<TipoTutela>) ReflectionTestUtils.getField(co.clinicalhouse.pqrsf.service.TipoTutelaService.class, "INICIALES");

    static CorreoEntrante correo(String de, String nombre, String asunto, String texto) {
        return new CorreoEntrante("<x>", de, nombre, asunto, LocalDateTime.now(), List.of(), false, texto, List.of(), List.of());
    }

    private static ClasificadorTutelas.Lectura leer(String de, String nombre, String asunto, String texto) {
        return ClasificadorTutelas.leer(correo(de, nombre, asunto, texto), TIPOS, false);
    }

    private static String tipo(String de, String asunto, String texto) {
        var l = leer(de, null, asunto, texto);
        return l.tipo() == null ? null : l.tipo().getNombre();
    }

    @Test
    void sacaLosDatosDeUnAutoAdmisorio() {
        var l = leer("j02pclcuc@cendoj.ramajudicial.gov.co", "Juzgado 02 Pequeñas Causas Laborales - N. De Santander - Cúcuta", "NOTIFICACIÓN ACCIÓN DE TUTELA 2026-00345",
                """
                Cordial saludo. Se notifica el auto que admite la acción de tutela.

                Radicado: %s
                Accionante: María Fernanda Pérez Niño C.C. 1.090.456.789
                Accionada: IPS CLINICAL HOUSE S.A.S.

                Se le concede el término de dos (2) días para rendir el informe solicitado, so pena de tener por ciertos los hechos.
                Contra el fallo procede la impugnación dentro de los tres (3) días siguientes. El incumplimiento da lugar a incidente de desacato.
                """.formatted(PROCESO));
        assertThat(l.tipo().getNombre()).isEqualTo("Acción de tutela");
        assertThat(l.oficial()).isTrue();
        assertThat(l.dudoso()).isFalse();
        assertThat(l.datos()).containsEntry("radicadoExterno", "54001410500220260034500")
                .containsEntry("entidad", "Juzgado 02 Pequeñas Causas Laborales - N. De Santander - Cúcuta")
                .containsEntry("accionante", "María Fernanda Pérez Niño").containsEntry("accionanteDocumento", "1090456789")
                .containsEntry("accionado", "IPS CLINICAL HOUSE S.A.S").containsEntry("correoEntidad", "j02pclcuc@cendoj.ramajudicial.gov.co");
        assertThat(l.plazo()).isEqualTo(2); // no los 3 días de la impugnación
        assertThat(l.unidad()).isEqualTo(TipoTutela.DIAS_HABILES);
    }

    @Test
    void distingueCadaActuacion() {
        String juez = "j01cm@cendoj.ramajudicial.gov.co";
        assertThat(tipo(juez, "APERTURA INCIDENTE DE DESACATO TUTELA 2026-00345", "Se requiere")).isEqualTo("Incidente de desacato");
        assertThat(tipo(juez, "Notificación fallo de tutela 2026-00345", "Se ordena")).isEqualTo("Fallo de tutela");
        assertThat(tipo(juez, "Concede impugnación tutela", "Se remite")).isEqualTo("Impugnación");
        assertThat(tipo(juez, "Auto admite tutela con medida provisional", "Cumplir")).isEqualTo("Medida provisional");
        assertThat(tipo(juez, "Vinculación acción de tutela", "Se vincula")).isEqualTo("Vinculación");
        // El asunto no dice nada: cuenta lo que se dice primero, no las advertencias del final
        assertThat(tipo(juez, "Notificación 2026-345", "Se notifica el auto admisorio de la tutela. " + "Se le advierte lo de siempre. ".repeat(20) + " so pena de incidente de desacato"))
                .isEqualTo("Acción de tutela");
        assertThat(tipo(juez, "Oficio 123", "Dentro de la acción de tutela de la referencia se profirió fallo de tutela que se adjunta")).isEqualTo("Fallo de tutela");
        assertThat(tipo(juez, "Reunión de jueces", "Los esperamos")).isNull();
    }

    @Test
    void reconoceLosEntesPorSuCuentaOPorLoQueDicen() {
        var l = leer("notificaciones@supersalud.gov.co", "Superintendencia Nacional de Salud", "Requerimiento de información radicado 20262100001234567",
                "Sírvase responder en el término de cinco (5) días hábiles sobre el usuario José Díaz.");
        assertThat(l.tipo().getNombre()).isEqualTo("Superintendencia Nacional de Salud");
        assertThat(l.datos()).containsEntry("radicadoExterno", "20262100001234567").containsEntry("entidad", "Superintendencia Nacional de Salud");
        assertThat(l.plazo()).isEqualTo(5);
        assertThat(tipo("regional.cucuta@procuraduria.gov.co", "Solicitud", "Remita la historia clínica")).isEqualTo("Procuraduría");
        assertThat(tipo("salud@nortedesantander.gov.co", "Visita de inspección", "Instituto Departamental de Salud")).isEqualTo("Otro ente de control");
    }

    @Test
    void elCiudadanoQueSoloHablaDeTutelasNoEntra() {
        assertThat(tipo("marta@gmail.com", "Queja: voy a poner una tutela", "Si no responden iré a la Supersalud y pondré una acción de tutela e incidente de desacato")).isNull();
        // …pero si reenvía la notificación del juzgado, o trae el número del proceso, sí
        var l = leer("juridica@gmail.com", null, "RV: Notificación tutela", "---------- Forwarded message ---------\nDe: Juzgado Quinto Civil <j05cm@cendoj.ramajudicial.gov.co>\n\nAccionante: Pedro Gómez Ruiz\nTérmino de 24 horas");
        assertThat(l.tipo().getNombre()).isEqualTo("Acción de tutela");
        assertThat(l.datos()).containsEntry("correoEntidad", "j05cm@cendoj.ramajudicial.gov.co");
        assertThat(l.notas()).anyMatch(n -> n.contains("reenviado"));
        assertThat(l.plazo()).isEqualTo(24);
        assertThat(l.unidad()).isEqualTo(TipoTutela.HORAS);
        assertThat(tipo("juridica@gmail.com", "Fallo de tutela", "Proceso " + PROCESO)).isEqualTo("Fallo de tutela");
    }

    @Test
    void terminosEnPalabrasYVariosTerminos() {
        String juez = "j01cm@cendoj.ramajudicial.gov.co";
        var l = leer(juez, null, "Tutela", "Rinda informe en el término improrrogable de cuarenta y ocho (48) horas. Las pruebas, dentro de un término de un (1) día.");
        assertThat(l.plazo() + l.unidad()).isEqualTo("1" + TipoTutela.DIAS_HABILES);
        assertThat(l.notas()).anyMatch(n -> n.contains("varios términos"));
        assertThat(leer(juez, null, "Tutela", "Responda en el plazo de veinticuatro horas").plazo()).isEqualTo(24);
        var sin = leer(juez, null, "Tutela", "Se notifica");
        assertThat(sin.plazo()).isNull();
        assertThat(sin.notas()).anyMatch(n -> n.contains("no se encontró el término"));
    }

    @Test
    void laTutelaNarradaYElAgenteOficioso() {
        var l = leer("j01cm@cendoj.ramajudicial.gov.co", null, "Tutela " + PROCESO,
                "El Juzgado Primero Civil Municipal de Cúcuta notifica la tutela instaurada por la señora ANA LUCÍA TORRES, identificada con C.C. 60.345.678, actuando como agente oficiosa de su hijo SAMUEL TORRES DÍAZ, contra la IPS Clinical House.");
        assertThat(l.datos()).containsEntry("accionante", "ANA LUCÍA TORRES").containsEntry("accionanteDocumento", "60345678")
                .containsEntry("afectado", "SAMUEL TORRES DÍAZ").containsEntry("entidad", "Juzgado Primero Civil Municipal de Cúcuta");
    }
}
