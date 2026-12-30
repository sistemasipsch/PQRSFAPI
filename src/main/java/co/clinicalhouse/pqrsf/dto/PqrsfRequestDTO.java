package co.clinicalhouse.pqrsf.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

public class PqrsfRequestDTO {

    @NotNull(message = "La fecha de recepción es obligatoria")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    @PastOrPresent(message = "La fecha de recepción no puede ser posterior a hoy")
    private LocalDate fechaRecepcion;

    // Familiar
    @NotBlank(message = "El primer apellido del familiar es obligatorio")
    @Size(max = 80, message = "El primer apellido del familiar no puede superar 80 caracteres")
    private String famPrimerApellido;

    // Opcional: hay personas con un solo apellido
    @Size(max = 80, message = "El segundo apellido del familiar no puede superar 80 caracteres")
    private String famSegundoApellido;

    @NotBlank(message = "El primer nombre del familiar es obligatorio")
    @Size(max = 80, message = "El primer nombre del familiar no puede superar 80 caracteres")
    private String famPrimerNombre;

    @Size(max = 80, message = "El segundo nombre del familiar no puede superar 80 caracteres")
    private String famSegundoNombre;

    @NotBlank(message = "El tipo de documento del familiar es obligatorio")
    @Size(max = 50, message = "El tipo de documento del familiar no puede superar 50 caracteres")
    private String famTipoDocumento;

    // Vacío solo con «Adulto/Menor sin identificación» (se valida en el servicio)
    @Pattern(regexp = "^([0-9]{3,15})?$", message = "El número de documento del familiar solo puede contener números (entre 3 y 15 dígitos)")
    private String famNumeroDocumento;

    // El formato PSIAU-FO-05 no pide el correo del familiar
    @Size(max = 150, message = "El correo del familiar no puede superar 150 caracteres")
    @Email(message = "El correo del familiar no es válido")
    private String famEmail;

    @NotBlank(message = "La dirección del familiar es obligatoria")
    @Size(max = 200, message = "La dirección del familiar no puede superar 200 caracteres")
    private String famDireccion;

    @NotBlank(message = "El teléfono del familiar es obligatorio")
    @Pattern(regexp = "^((\\+57 )?(3[0-9]{9}|60[0-9]{8})|\\+(?!57 )[0-9]{1,4} [0-9]{7,15})$", message = "Teléfono del familiar no válido. En Colombia debe tener 10 números y empezar por 3 (celular) o 60 (fijo); solo números, sin puntos, guiones, letras ni espacios")
    private String famTelefono;

    // Paciente
    @NotBlank(message = "El primer apellido del paciente es obligatorio")
    @Size(max = 80, message = "El primer apellido del paciente no puede superar 80 caracteres")
    private String pacPrimerApellido;

    // Opcional: hay personas con un solo apellido
    @Size(max = 80, message = "El segundo apellido del paciente no puede superar 80 caracteres")
    private String pacSegundoApellido;

    @NotBlank(message = "El primer nombre del paciente es obligatorio")
    @Size(max = 80, message = "El primer nombre del paciente no puede superar 80 caracteres")
    private String pacPrimerNombre;

    @Size(max = 80, message = "El segundo nombre del paciente no puede superar 80 caracteres")
    private String pacSegundoNombre;

    @NotBlank(message = "El tipo de documento del paciente es obligatorio")
    @Size(max = 50, message = "El tipo de documento del paciente no puede superar 50 caracteres")
    private String pacTipoDocumento;

    // Vacío solo con «Adulto/Menor sin identificación» (se valida en el servicio)
    @Pattern(regexp = "^([0-9]{3,15})?$", message = "El número de documento del paciente solo puede contener números (entre 3 y 15 dígitos)")
    private String pacNumeroDocumento;

    @NotBlank(message = "El correo electrónico del paciente es obligatorio")
    @Size(max = 150, message = "El correo del paciente no puede superar 150 caracteres")
    @Email(message = "El correo del paciente no es válido")
    private String pacEmail;

    @NotBlank(message = "La dirección del paciente es obligatoria")
    @Size(max = 200, message = "La dirección del paciente no puede superar 200 caracteres")
    private String pacDireccion;

    @NotBlank(message = "El teléfono del paciente es obligatorio")
    @Pattern(regexp = "^((\\+57 )?(3[0-9]{9}|60[0-9]{8})|\\+(?!57 )[0-9]{1,4} [0-9]{7,15})$", message = "Teléfono del paciente no válido. En Colombia debe tener 10 números y empezar por 3 (celular) o 60 (fijo); solo números, sin puntos, guiones, letras ni espacios")
    private String pacTelefono;

    @NotBlank(message = "El régimen de afiliación es obligatorio")
    @Size(max = 50, message = "El régimen de afiliación no puede superar 50 caracteres")
    private String pacRegimen;

    @NotBlank(message = "La entidad (EPS) es obligatoria")
    @Size(max = 120, message = "La entidad (EPS) no puede superar 120 caracteres")
    private String pacEntidad;

    @NotBlank(message = "El tipo de población es obligatorio")
    @Size(max = 50, message = "El tipo de población no puede superar 50 caracteres")
    private String pacPoblacion;

    // Detalle Solicitud
    @NotBlank(message = "El tipo de solicitud es obligatorio")
    @Pattern(regexp = "^(\\([PQRSFT]\\) .{3,25})?$", message = "El tipo de solicitud no es válido")
    private String tipoPeticion;

    @NotBlank(message = "La descripción de la solicitud es obligatoria")
    @Size(max = 20000, message = "La descripción de la solicitud no puede superar 20000 caracteres")
    private String descripcionPeticion;

    // Forma Respuesta (A, B, C)
    @NotBlank(message = "Debe seleccionar un medio de respuesta (A, B, o C)")
    @Pattern(regexp = "^[ABC]$", message = "El medio de respuesta debe ser A, B o C")
    private String medioRespuesta;

    @Size(max = 2000, message = "Las observaciones no pueden superar los 2000 caracteres")
    private String observaciones;

    @Size(max = 200000, message = "La firma es demasiado grande; bórrela y firme de nuevo")
    private String firma;
    @Pattern(regexp = "^([0-9]{3,15})?$", message = "La C.C. de quien firma solo puede contener números (entre 3 y 15 dígitos)")
    private String firmaDocumento;

    // Canales
    @Size(max = 200, message = "La dirección de respuesta no puede superar 200 caracteres")
    private String respDireccion;
    @Size(max = 100, message = "El barrio no puede superar 100 caracteres")
    private String respBarrio;
    @Size(max = 100, message = "El municipio no puede superar 100 caracteres")
    private String respMunicipio;
    @Pattern(regexp = "^((\\+57 )?3[0-9]{9}|\\+(?!57 )[0-9]{1,4} [0-9]{7,15})?$", message = "Celular no válido. En Colombia debe tener 10 números y empezar por 3; solo números, sin puntos, guiones, letras ni espacios")
    private String respCelular;
    @Pattern(regexp = "^(60[0-9]{8})?$", message = "Teléfono fijo no válido. Debe tener 10 números y empezar por 60 (ej. 6041234567)")
    private String respTelefono;
    @Size(max = 150, message = "El correo de respuesta no puede superar 150 caracteres")
    @Email(message = "El correo de respuesta no es válido")
    private String respCorreo;

    public PqrsfRequestDTO() {}

    // Getters y Setters
    public LocalDate getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDate fechaRecepcion) { this.fechaRecepcion = fechaRecepcion; }

    public String getFamPrimerApellido() { return famPrimerApellido; }
    public void setFamPrimerApellido(String famPrimerApellido) { this.famPrimerApellido = famPrimerApellido; }

    public String getFamSegundoApellido() { return famSegundoApellido; }
    public void setFamSegundoApellido(String famSegundoApellido) { this.famSegundoApellido = famSegundoApellido; }

    public String getFamPrimerNombre() { return famPrimerNombre; }
    public void setFamPrimerNombre(String famPrimerNombre) { this.famPrimerNombre = famPrimerNombre; }

    public String getFamSegundoNombre() { return famSegundoNombre; }
    public void setFamSegundoNombre(String famSegundoNombre) { this.famSegundoNombre = famSegundoNombre; }

    public String getFamTipoDocumento() { return famTipoDocumento; }
    public void setFamTipoDocumento(String famTipoDocumento) { this.famTipoDocumento = famTipoDocumento; }

    public String getFamNumeroDocumento() { return famNumeroDocumento; }
    public void setFamNumeroDocumento(String famNumeroDocumento) { this.famNumeroDocumento = famNumeroDocumento; }

    public String getFamEmail() { return famEmail; }
    public void setFamEmail(String famEmail) { this.famEmail = famEmail; }

    public String getFamDireccion() { return famDireccion; }
    public void setFamDireccion(String famDireccion) { this.famDireccion = famDireccion; }

    public String getFamTelefono() { return famTelefono; }
    public void setFamTelefono(String famTelefono) { this.famTelefono = famTelefono; }

    public String getPacPrimerApellido() { return pacPrimerApellido; }
    public void setPacPrimerApellido(String pacPrimerApellido) { this.pacPrimerApellido = pacPrimerApellido; }

    public String getPacSegundoApellido() { return pacSegundoApellido; }
    public void setPacSegundoApellido(String pacSegundoApellido) { this.pacSegundoApellido = pacSegundoApellido; }

    public String getPacPrimerNombre() { return pacPrimerNombre; }
    public void setPacPrimerNombre(String pacPrimerNombre) { this.pacPrimerNombre = pacPrimerNombre; }

    public String getPacSegundoNombre() { return pacSegundoNombre; }
    public void setPacSegundoNombre(String pacSegundoNombre) { this.pacSegundoNombre = pacSegundoNombre; }

    public String getPacTipoDocumento() { return pacTipoDocumento; }
    public void setPacTipoDocumento(String pacTipoDocumento) { this.pacTipoDocumento = pacTipoDocumento; }

    public String getPacNumeroDocumento() { return pacNumeroDocumento; }
    public void setPacNumeroDocumento(String pacNumeroDocumento) { this.pacNumeroDocumento = pacNumeroDocumento; }

    public String getPacEmail() { return pacEmail; }
    public void setPacEmail(String pacEmail) { this.pacEmail = pacEmail; }

    public String getPacDireccion() { return pacDireccion; }
    public void setPacDireccion(String pacDireccion) { this.pacDireccion = pacDireccion; }

    public String getPacTelefono() { return pacTelefono; }
    public void setPacTelefono(String pacTelefono) { this.pacTelefono = pacTelefono; }

    public String getPacRegimen() { return pacRegimen; }
    public void setPacRegimen(String pacRegimen) { this.pacRegimen = pacRegimen; }

    public String getPacEntidad() { return pacEntidad; }
    public void setPacEntidad(String pacEntidad) { this.pacEntidad = pacEntidad; }

    public String getPacPoblacion() { return pacPoblacion; }
    public void setPacPoblacion(String pacPoblacion) { this.pacPoblacion = pacPoblacion; }

    public String getTipoPeticion() { return tipoPeticion; }
    public void setTipoPeticion(String tipoPeticion) { this.tipoPeticion = tipoPeticion; }

    public String getDescripcionPeticion() { return descripcionPeticion; }
    public void setDescripcionPeticion(String descripcionPeticion) { this.descripcionPeticion = descripcionPeticion; }

    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }

    public String getFirma() { return firma; }
    public void setFirma(String firma) { this.firma = firma; }

    public String getFirmaDocumento() { return firmaDocumento; }
    public void setFirmaDocumento(String firmaDocumento) { this.firmaDocumento = firmaDocumento; }

    public String getMedioRespuesta() { return medioRespuesta; }
    public void setMedioRespuesta(String medioRespuesta) { this.medioRespuesta = medioRespuesta; }

    public String getRespDireccion() { return respDireccion; }
    public void setRespDireccion(String respDireccion) { this.respDireccion = respDireccion; }

    public String getRespBarrio() { return respBarrio; }
    public void setRespBarrio(String respBarrio) { this.respBarrio = respBarrio; }

    public String getRespMunicipio() { return respMunicipio; }
    public void setRespMunicipio(String respMunicipio) { this.respMunicipio = respMunicipio; }

    public String getRespCelular() { return respCelular; }
    public void setRespCelular(String respCelular) { this.respCelular = respCelular; }

    public String getRespTelefono() { return respTelefono; }
    public void setRespTelefono(String respTelefono) { this.respTelefono = respTelefono; }

    public String getRespCorreo() { return respCorreo; }
    public void setRespCorreo(String respCorreo) { this.respCorreo = respCorreo; }

    // Autorización de tratamiento de datos personales (obligatoria para radicar)
    private Boolean aceptaTratamientoDatos;
    @Size(max = 30, message = "La versión de la política no puede superar 30 caracteres")
    private String versionPoliticaDatos;

    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public String getVersionPoliticaDatos() { return versionPoliticaDatos; }
    public void setVersionPoliticaDatos(String v) { this.versionPoliticaDatos = v; }

    /** Sede de la IPS (opcional): si no se elige, la solicitud queda «Sin sede» para asignarla desde el panel. */
    @Size(max = 120, message = "La sede no es válida")
    private String sede;

    /** Radicación manual: consecutivo elegido; vacío = el principal. En los formularios públicos se ignora. */
    @Size(max = 20, message = "El consecutivo no es válido")
    private String serie;

    /** Ente de control que la envió, si llegó en papel por uno. Solo se tiene en cuenta en la radicación manual. */
    @Size(max = 150, message = "El ente de control no puede pasar de 150 caracteres")
    private String enteControl;

    public String getEnteControl() { return enteControl; }
    public void setEnteControl(String enteControl) { this.enteControl = enteControl; }

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }

    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
}
