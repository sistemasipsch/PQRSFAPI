package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.Pqrsf;

public interface EmailService {
    /** Correo de verificación / constancia al ciudadano (remitente y paciente). */
    void enviarReciboRadicacionUsuario(Pqrsf pqrsf);

    /** Notificación de nueva solicitud a la Jefe SIAU. */
    void enviarNotificacionTrazaJefeSiau(Pqrsf pqrsf);

    void enviarNotificacionCambioEstado(Pqrsf pqrsf, String estadoAnterior, String nuevoEstado, String observacion);

    /** Constancia de radicación al solicitante de un reintegro. */
    void enviarReciboReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro);

    /** Aviso de nueva solicitud de reintegro al SIAU. */
    void enviarNotificacionReintegroJefeSiau(co.clinicalhouse.pqrsf.model.Reintegro reintegro);

    void enviarCambioEstadoReintegro(co.clinicalhouse.pqrsf.model.Reintegro reintegro, String estadoAnterior,
                                     String nuevoEstado, String observacion);

    /** Aviso de nueva encuesta de satisfacción al SIAU. */
    void enviarNotificacionEncuestaJefeSiau(co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion encuesta);

    void enviarCodigoRecuperacion(String destinoCorreo, String nombreUsuario, String codigo);

    /**
     * Envía de forma síncrona la respuesta oficial al ciudadano.
     * @return true si se envió por SMTP, false si el correo está deshabilitado (modo simulación).
     * @throws IllegalStateException si el servidor de correo rechaza el envío.
     */
    boolean enviarRespuestaCiudadano(Pqrsf pqrsf, String destino, String asunto, String mensaje,
                                     co.clinicalhouse.pqrsf.mail.Firma firma);
}
