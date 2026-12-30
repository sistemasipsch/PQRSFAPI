package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.Pqrsf;

public interface EmailService {
    /** Correo de verificación / constancia al ciudadano (remitente y paciente). */
    void enviarReciboRadicacionUsuario(Pqrsf pqrsf);

    /** Responde el correo con el que llegó una solicitud: ya quedó registrada, con qué número y qué datos faltaron. */
    void responderCorreoRadicado(co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO pqrsf, String destino, String asunto, String mensajeId,
                                 java.util.List<String> faltantes);

    /**
     * Le explica a quien escribió por qué su correo no se radicó. Síncrono: false = el correo del sistema está desactivado;
     * lanza {@link IllegalStateException} si no se pudo enviar.
     */
    boolean enviarCancelacionCorreo(String destino, String asunto, String mensaje, String mensajeId, co.clinicalhouse.pqrsf.mail.Firma firma);

    /** Avisa al jefe SIAU que llegó un correo a la sala de espera y hay que revisarlo. */
    void enviarAvisoSalaEspera(co.clinicalhouse.pqrsf.dto.SolicitudCorreoDTO correo);

    /** Avisa a un funcionario que quedó encargado de una PQRSF. */
    void enviarAsignacion(Pqrsf pqrsf, String destino, String nombre, String asignadaPor);

    /** Notificación de nueva solicitud a la Jefe SIAU. */
    void enviarNotificacionTrazaJefeSiau(Pqrsf pqrsf);

    void enviarNotificacionCambioEstado(Pqrsf pqrsf, String estadoAnterior, String nuevoEstado, String observacion);

    /** Constancia de radicación al solicitante de un reintegro. */
    void enviarReciboReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro);

    /** Aviso de nueva solicitud de reintegro al SIAU. */
    void enviarNotificacionReintegroJefeSiau(co.clinicalhouse.pqrsf.model.Reintegro reintegro);

    /** Resultado de reenviar un aviso: a quién le llegó, cuántos archivos llevaba y cuáles no se pudieron incluir. */
    record Reenvio(String destino, int enviados, java.util.List<String> faltantes) {
        /** Para el funcionario y la trazabilidad. */
        public String descripcion() {
            return "Correo reenviado a " + destino + (enviados == 0 ? "." : " con " + enviados + (enviados == 1 ? " archivo." : " archivos."))
                    + (faltantes.isEmpty() ? "" : " No se pudieron incluir: " + String.join(", ", faltantes) + ".");
        }
    }

    /** Repite completo a la jefe del SIAU el correo de una PQRSF nueva, con sus adjuntos. Síncrono: si no sale, lanza el motivo. */
    Reenvio reenviarAvisoPqrsf(Pqrsf pqrsf);

    /** Igual que {@link #reenviarAvisoPqrsf}, para un reintegro. */
    Reenvio reenviarAvisoReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro);

    void enviarCambioEstadoReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro, String estadoAnterior,
                                     String nuevoEstado, String observacion);

    /** Aviso de nueva encuesta de satisfacción al SIAU. */
    void enviarNotificacionEncuestaJefeSiau(co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion encuesta);

    /** ¿Se envían correos de verdad? (false = modo simulación). */
    boolean correoHabilitado();

    /**
     * Envía una solicitud interna a otra entidad. Síncrono: false = el correo del sistema está desactivado;
     * lanza {@link IllegalStateException} si no se pudo enviar.
     */
    boolean enviarSolicitudInterna(co.clinicalhouse.pqrsf.model.Salida solicitud, co.clinicalhouse.pqrsf.mail.Firma firma);

    /** Respuesta con la que se soluciona un reintegro. Síncrono, igual que la solicitud interna. */
    boolean enviarSolucionReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro, String asunto, String mensaje, co.clinicalhouse.pqrsf.mail.Firma firma,
                                    java.util.List<co.clinicalhouse.pqrsf.model.ReintegroAdjunto> archivos);

    /** Avisa al jefe SIAU que llegó una tutela o un requerimiento: radicado, o en la sala de espera si hay que revisarlo. */
    void enviarAvisoTutela(co.clinicalhouse.pqrsf.dto.TutelaResponseDTO tutela);

    /** Avisa a un funcionario que quedó encargado de una tutela. */
    void enviarAsignacionTutela(co.clinicalhouse.pqrsf.dto.TutelaResponseDTO tutela, String destino, String nombre, String asignadaPor);

    /** Respuesta al juzgado o al ente de control, a {@code tutela.getCorreoEntidad()}. Síncrono, igual que la solicitud interna. */
    boolean enviarSolucionTutela(co.clinicalhouse.pqrsf.model.Tutela tutela, String asunto, String mensaje, co.clinicalhouse.pqrsf.mail.Firma firma,
                                 java.util.List<co.clinicalhouse.pqrsf.model.TutelaAdjunto> archivos);

    /** Aviso del semáforo a un funcionario. Síncrono: devuelve true solo si el correo salió. */
    boolean enviarAlertaSemaforo(String destino, String asunto, String html);

    void enviarCodigoRecuperacion(String destinoCorreo, String nombreUsuario, String codigo);

    /**
     * Envía de forma síncrona la respuesta oficial al ciudadano.
     * @return true si se envió por SMTP, false si el correo está deshabilitado (modo simulación).
     * @throws IllegalStateException si el servidor de correo rechaza el envío.
     */
    boolean enviarRespuestaCiudadano(Pqrsf pqrsf, String destino, String asunto, String mensaje,
                                     co.clinicalhouse.pqrsf.mail.Firma firma, java.util.List<co.clinicalhouse.pqrsf.model.PqrsfAdjunto> archivos);
}
