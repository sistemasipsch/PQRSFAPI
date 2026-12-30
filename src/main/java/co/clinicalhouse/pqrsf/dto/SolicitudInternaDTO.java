package co.clinicalhouse.pqrsf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Solicitud que la IPS le envía a otra entidad desde el panel. */
public class SolicitudInternaDTO {

    @NotBlank(message = "Elija la sede que envía la solicitud.")
    private String sede;

    @NotBlank(message = "Escriba la entidad a la que se dirige.")
    @Size(max = 200, message = "La entidad no puede superar 200 caracteres.")
    private String entidad;

    @Size(max = 200, message = "El destinatario no puede superar 200 caracteres.")
    private String dirigidoA;

    /** Uno o varios, separados por coma. */
    @NotBlank(message = "Escriba el correo de destino.")
    private String correoDestino;

    private String copia;

    @NotBlank(message = "El asunto es obligatorio.")
    @Size(max = 200, message = "El asunto no puede superar 200 caracteres.")
    private String asunto;

    @NotBlank(message = "La descripción es obligatoria.")
    @Size(min = 10, message = "La descripción debe tener al menos 10 caracteres.")
    private String mensaje;

    /** Numeración elegida (Configuración → Consecutivos); vacía = la principal. */
    private String serie;

    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
    public String getEntidad() { return entidad; }
    public void setEntidad(String entidad) { this.entidad = entidad; }
    public String getDirigidoA() { return dirigidoA; }
    public void setDirigidoA(String dirigidoA) { this.dirigidoA = dirigidoA; }
    public String getCorreoDestino() { return correoDestino; }
    public void setCorreoDestino(String correoDestino) { this.correoDestino = correoDestino; }
    public String getCopia() { return copia; }
    public void setCopia(String copia) { this.copia = copia; }
    public String getAsunto() { return asunto; }
    public void setAsunto(String asunto) { this.asunto = asunto; }
    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }
    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }
}
