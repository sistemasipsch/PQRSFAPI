package co.clinicalhouse.pqrsf.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Respuestas del formulario público de la encuesta de satisfacción (JSON). */
public class EncuestaRequestDTO {

    // Nombre del paciente por partes (se validan en NombrePersona)
    private String pacientePrimerApellido;
    private String pacienteSegundoApellido;
    private String pacientePrimerNombre;
    private String pacienteSegundoNombre;

    @NotBlank(message = "Seleccione el tipo de documento de identidad.")
    @Size(max = 60, message = "El tipo de documento no es válido.")
    private String tipoDocumento;

    @NotBlank(message = "El documento de identidad es obligatorio.")
    @Pattern(regexp = "^[0-9]{3,15}$", message = "El documento de identidad solo puede contener números, sin puntos, guiones, letras ni espacios (entre 3 y 15 dígitos).")
    private String documento;

    @NotBlank(message = "El teléfono de contacto es obligatorio.")
    @Pattern(regexp = "^((\\+57 )?(3[0-9]{9}|60[0-9]{8})|\\+(?!57 )[0-9]{1,4} [0-9]{7,15})$", message = "Teléfono de contacto no válido. En Colombia debe tener 10 números y empezar por 3 (celular) o 60 (fijo); solo números, sin puntos, guiones, letras ni espacios.")
    private String telefono;

    @NotBlank(message = "Seleccione la entidad a la que pertenece o si es servicio particular.")
    @Size(max = 150, message = "La entidad es demasiado larga.")
    private String entidad;

    @NotBlank(message = "Seleccione la sede en la que recibió la atención.")
    @Size(max = 150, message = "La sede es demasiado larga.")
    private String sede;

    @NotBlank(message = "Seleccione el servicio que recibió.")
    @Size(max = 150, message = "El servicio es demasiado largo.")
    private String servicio;

    @NotBlank(message = "Indique el profesional que lo atendió.")
    @Size(max = 200, message = "El nombre del profesional es demasiado largo.")
    private String profesional;

    @NotBlank(message = "Califique la atención recibida por parte del personal asistencial.")
    private String atencionAsistencial;

    @NotBlank(message = "Califique la atención recibida por parte del personal asistencial (segunda pregunta).")
    private String atencionAsistencial2;

    /** Opcional en el formato. */
    private String canales;

    @NotBlank(message = "Califique su experiencia global con los servicios de Clinical House.")
    private String experienciaGlobal;

    @NotBlank(message = "Indique si recomendaría los servicios de Clinical House.")
    private String recomendaria;

    @NotBlank(message = "Indique qué servicio le gustaría que mejoremos y por qué.")
    @Size(max = 3000, message = "La respuesta sobre qué servicio mejorar es demasiado larga (máximo 3000 caracteres).")
    private String servicioMejorar;

    @Size(max = 3000, message = "La respuesta sobre qué espera encontrar es demasiado larga (máximo 3000 caracteres).")
    private String expectativas;

    private Boolean aceptaTratamientoDatos;
    /** Casilla «No soy un robot» del formulario (obligatoria). */
    private Boolean noSoyRobot;

    public String getPacientePrimerApellido() { return pacientePrimerApellido; }
    public void setPacientePrimerApellido(String v) { this.pacientePrimerApellido = v; }
    public String getPacienteSegundoApellido() { return pacienteSegundoApellido; }
    public void setPacienteSegundoApellido(String v) { this.pacienteSegundoApellido = v; }
    public String getPacientePrimerNombre() { return pacientePrimerNombre; }
    public void setPacientePrimerNombre(String v) { this.pacientePrimerNombre = v; }
    public String getPacienteSegundoNombre() { return pacienteSegundoNombre; }
    public void setPacienteSegundoNombre(String v) { this.pacienteSegundoNombre = v; }
    public String getTipoDocumento() { return tipoDocumento; }
    public void setTipoDocumento(String v) { this.tipoDocumento = v; }
    public String getDocumento() { return documento; }
    public void setDocumento(String v) { this.documento = v; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String v) { this.telefono = v; }
    public String getEntidad() { return entidad; }
    public void setEntidad(String v) { this.entidad = v; }
    /** Radicación manual: consecutivo elegido; vacío = el principal. En los formularios públicos se ignora. */
    @Size(max = 20, message = "El consecutivo no es válido")
    private String serie;

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }

    public String getSede() { return sede; }
    public void setSede(String v) { this.sede = v; }
    public String getServicio() { return servicio; }
    public void setServicio(String v) { this.servicio = v; }
    public String getProfesional() { return profesional; }
    public void setProfesional(String v) { this.profesional = v; }
    public String getAtencionAsistencial() { return atencionAsistencial; }
    public void setAtencionAsistencial(String v) { this.atencionAsistencial = v; }
    public String getAtencionAsistencial2() { return atencionAsistencial2; }
    public void setAtencionAsistencial2(String v) { this.atencionAsistencial2 = v; }
    public String getCanales() { return canales; }
    public void setCanales(String v) { this.canales = v; }
    public String getExperienciaGlobal() { return experienciaGlobal; }
    public void setExperienciaGlobal(String v) { this.experienciaGlobal = v; }
    public String getRecomendaria() { return recomendaria; }
    public void setRecomendaria(String v) { this.recomendaria = v; }
    public String getServicioMejorar() { return servicioMejorar; }
    public void setServicioMejorar(String v) { this.servicioMejorar = v; }
    public String getExpectativas() { return expectativas; }
    public void setExpectativas(String v) { this.expectativas = v; }
    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public Boolean getNoSoyRobot() { return noSoyRobot; }
    public void setNoSoyRobot(Boolean v) { this.noSoyRobot = v; }
}
