package co.clinicalhouse.pqrsf.correo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VocabularioPqrsfTest {

    private final VocabularioPqrsf vocabulario = new VocabularioPqrsf(List.of("queja", "reclamo", "petición", "tutela"));

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "me djearon caer al niño, ni las solicitudes me las aceptan, el fisio lo dejo caer | (Q) Queja",
            "Son lo peor, su servicio es una mrd | (Q) Queja",
            "La enfermera fue muy grosera con mi papá | (Q) Queja",
            "No me han querido entregar el medicamento | (R) Reclamo",
            "Llevo dos meses esperando la cita con el especialista | (R) Reclamo",
            "Me cancelaron la terapia otra vez | (R) Reclamo",
            "Necesito por favor una copia de la historia clínica | (P) Petición",
            "Quiero agradecerles por la atención brindada a mi madre | (F) Felicitación",
            "Tengo una queja: no me entregaron las gasas | (Q) Queja"})
    void reconoceLoQueSeQuiereDecir(String texto, String tipo) {
        assertThat(vocabulario.buscar(texto).tipo()).isEqualTo(tipo);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "¿Confirmamos la reunión del martes a las 8?", "Adjunto la factura de noviembre para su pago", "Gracias, quedo atenta",
            "Le comparto el acta del comité y el listado de asistencia", "Feliz cumpleaños, un abrazo", "Oferta: 20% de descuento en papelería",
            "Buenos días, envío el cronograma de turnos de enero"})
    void dejaPasarLosCorreosNormales(String texto) {
        assertThat(vocabulario.buscar(texto).encontradas()).isEmpty();
    }
}
