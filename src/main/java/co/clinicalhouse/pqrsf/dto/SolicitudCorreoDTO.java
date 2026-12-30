package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.SolicitudCorreo;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Correo en la sala de espera (o cancelado), como lo muestra el panel. {@code consecutivo}: solo si ya se radicó; {@code tiempo}: solo mientras espera. */
public record SolicitudCorreoDTO(Long id, String estado, String remitente, String nombreRemitente, String asunto, String mensaje,
                                 LocalDateTime recibidoEl, String motivo, Map<String, String> datos, List<String> faltantes,
                                 List<String> notas, List<SolicitudCorreo.Adjunto> adjuntos, String resueltaPor,
                                 LocalDateTime resueltaEl, String motivoRechazo, String correoCancelacion,
                                 String consecutivo, Tiempo tiempo, String enteControl) {

    /** Semáforo del plazo, con los mismos nombres que en {@link PqrsfResponseDTO}. Corre desde la fecha del correo. */
    public record Tiempo(String nivelRiesgo, long plazoHoras, boolean horasLaborales, LocalDateTime fechaLimite, String nivelSemaforo,
                         String urgencia, String tiempoRespuestaTexto) {

        public static Tiempo de(SlaPolicy.Evaluacion e) {
            return new Tiempo(e.riesgo().name(), e.plazoHoras(), e.laboral(), e.fechaLimite(), e.semaforo().name(), SlaPolicy.urgencia(e).name(), e.texto());
        }
    }
}
