package co.clinicalhouse.pqrsf.model;

import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "pqrsf")
public class Pqrsf {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String consecutivo;

    /** Consecutivo CH con el que salió la respuesta que la solucionó; null si sigue abierta (o se cerró antes de existir esta numeración). */
    @Column(name = "consecutivo_respuesta", length = 255)
    private String consecutivoRespuesta;

    public String getConsecutivoRespuesta() { return consecutivoRespuesta; }
    public void setConsecutivoRespuesta(String consecutivoRespuesta) { this.consecutivoRespuesta = consecutivoRespuesta; }

    @Column(name = "fecha_recepcion", nullable = false)
    private LocalDate fechaRecepcion;

    @Column(name = "fecha_radicacion", nullable = false, updatable = false)
    private LocalDateTime fechaRadicacion = LocalDateTime.now();

    /** Desde cuándo corre el plazo, si no es desde la radicación: la fecha del correo en las que llegaron por correo. */
    @Column(name = "inicio_plazo", updatable = false)
    private LocalDateTime inicioPlazo;

    // ==================== DATOS DEL FAMILIAR / ACOMPAÑANTE ====================
    @Column(name = "fam_primer_apellido", nullable = false, length = 80)
    private String famPrimerApellido;

    @Column(name = "fam_segundo_apellido", nullable = false, length = 80)
    private String famSegundoApellido;

    @Column(name = "fam_primer_nombre", nullable = false, length = 80)
    private String famPrimerNombre;

    @Column(name = "fam_segundo_nombre", length = 80)
    private String famSegundoNombre;

    @Column(name = "fam_tipo_documento", nullable = false, length = 50)
    private String famTipoDocumento;

    @Column(name = "fam_numero_documento", nullable = false, length = 30)
    private String famNumeroDocumento;

    @Column(name = "fam_email", nullable = false, length = 150)
    private String famEmail;

    @Column(name = "fam_direccion", nullable = false, length = 200)
    private String famDireccion;

    @Column(name = "fam_telefono", nullable = false, length = 30)
    private String famTelefono;

    // ==================== DATOS DEL PACIENTE ====================
    @Column(name = "pac_primer_apellido", nullable = false, length = 80)
    private String pacPrimerApellido;

    @Column(name = "pac_segundo_apellido", nullable = false, length = 80)
    private String pacSegundoApellido;

    @Column(name = "pac_primer_nombre", nullable = false, length = 80)
    private String pacPrimerNombre;

    @Column(name = "pac_segundo_nombre", length = 80)
    private String pacSegundoNombre;

    @Column(name = "pac_tipo_documento", nullable = false, length = 50)
    private String pacTipoDocumento;

    @Column(name = "pac_numero_documento", nullable = false, length = 30)
    private String pacNumeroDocumento;

    @Column(name = "pac_email", nullable = false, length = 150)
    private String pacEmail;

    @Column(name = "pac_direccion", nullable = false, length = 200)
    private String pacDireccion;

    @Column(name = "pac_telefono", nullable = false, length = 30)
    private String pacTelefono;

    @Column(name = "pac_regimen", nullable = false, length = 50)
    private String pacRegimen;

    @Column(name = "pac_entidad", nullable = false, length = 120)
    private String pacEntidad;

    @Column(name = "pac_poblacion", nullable = false, length = 50)
    private String pacPoblacion;

    // ==================== DETALLE DE LA SOLICITUD ====================
    @Column(name = "tipo_solicitud", nullable = false, length = 30)
    private String tipoSolicitud;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String descripcion;

    /** Observaciones del formato PSIAU-FO-05 (opcional). */
    @Column(columnDefinition = "TEXT")
    private String observaciones;

    /** Firma dibujada en el formulario: imagen PNG como data URL (opcional). */
    @Column(columnDefinition = "TEXT")
    private String firma;

    /** C.C. de quien firma (opcional). */
    @Column(name = "firma_documento", length = 30)
    private String firmaDocumento;

    // ==================== FORMA DE RESPUESTA (A, B, o C) ====================
    @Column(name = "medio_respuesta", nullable = false, length = 2)
    private String medioRespuesta; // 'A', 'B', 'C'

    // Opción A: Domicilio
    @Column(name = "resp_direccion", length = 200)
    private String respDireccion;

    @Column(name = "resp_barrio", length = 100)
    private String respBarrio;

    @Column(name = "resp_municipio", length = 100)
    private String respMunicipio;

    // Opción B: Personalmente / Telefónica
    @Column(name = "resp_celular", length = 30)
    private String respCelular;

    @Column(name = "resp_telefono_fijo", length = 30)
    private String respTelefonoFijo;

    // Opción C: Correo Electrónico
    @Column(name = "resp_correo", length = 150)
    private String respCorreo;

    // ==================== ESTADO Y TRAZA ====================
    @Column(nullable = false, length = 30)
    private String estado = "radicado";

    @Column(name = "responsable_asignado", length = 150)
    private String responsableAsignado = "Sin asignar";

    /** Sede de la IPS (la elige el ciudadano en el formulario; si no, queda libre para asignarla desde el panel). */
    @Column(length = 120)
    private String sede;

    @Column(length = 120)
    private String area;

    // ==================== ORIGEN Y AUTORÍA DE LA RADICACIÓN ====================
    public static final String ORIGEN_WEB = "WEB";
    public static final String ORIGEN_MANUAL = "MANUAL";
    public static final String ORIGEN_CORREO = "CORREO";
    /** Dato obligatorio que no venía en una solicitud recibida por correo. */
    public static final String NO_INFORMADO = "No informado";

    /** WEB = formulario público; MANUAL = la radicó un funcionario; CORREO = llegó al buzón de la jefe. Null en registros antiguos (= WEB). */
    @Column(length = 20)
    private String origen;

    /** Ente de control por el que llegó (Supersalud, Personería…), por correo o en papel; null si la presentó una persona. */
    @Column(name = "ente_control", length = 150)
    private String enteControl;

    /** Funcionario que radicó (solo radicación manual). El nombre se guarda para conservarlo si la cuenta cambia. */
    @Column(name = "radicado_por", length = 150)
    private String radicadoPor;

    @Column(name = "radicado_por_nombre", length = 120)
    private String radicadoPorNombre;

    /** Funcionario que asignó el área actual (al radicar manualmente o después, desde la gestión). */
    @Column(name = "area_asignada_por", length = 150)
    private String areaAsignadaPor;

    @Column(name = "area_asignada_por_nombre", length = 120)
    private String areaAsignadaPorNombre;

    @Column(name = "fecha_asignacion_area")
    private LocalDateTime fechaAsignacionArea;

    public String getEnteControl() { return enteControl; }
    public void setEnteControl(String enteControl) { this.enteControl = enteControl == null || enteControl.isBlank() ? null : enteControl; }
    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }
    public String getRadicadoPor() { return radicadoPor; }
    public void setRadicadoPor(String v) { this.radicadoPor = v; }
    public String getRadicadoPorNombre() { return radicadoPorNombre; }
    public void setRadicadoPorNombre(String v) { this.radicadoPorNombre = v; }
    public String getAreaAsignadaPor() { return areaAsignadaPor; }
    public void setAreaAsignadaPor(String v) { this.areaAsignadaPor = v; }
    public String getAreaAsignadaPorNombre() { return areaAsignadaPorNombre; }
    public void setAreaAsignadaPorNombre(String v) { this.areaAsignadaPorNombre = v; }
    public LocalDateTime getFechaAsignacionArea() { return fechaAsignacionArea; }
    public void setFechaAsignacionArea(LocalDateTime v) { this.fechaAsignacionArea = v; }

    /** Evidencia de la autorización de tratamiento de datos dada por el ciudadano al radicar. */
    @Column(name = "acepta_tratamiento_datos")
    private Boolean aceptaTratamientoDatos;

    @Column(name = "fecha_aceptacion_datos")
    private LocalDateTime fechaAceptacionDatos;

    @Column(name = "version_politica_datos", length = 30)
    private String versionPoliticaDatos;

    @Column(name = "ip_aceptacion_datos", length = 60)
    private String ipAceptacionDatos;

    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public LocalDateTime getFechaAceptacionDatos() { return fechaAceptacionDatos; }
    public void setFechaAceptacionDatos(LocalDateTime v) { this.fechaAceptacionDatos = v; }
    public String getVersionPoliticaDatos() { return versionPoliticaDatos; }
    public void setVersionPoliticaDatos(String v) { this.versionPoliticaDatos = v; }
    public String getIpAceptacionDatos() { return ipAceptacionDatos; }
    public void setIpAceptacionDatos(String v) { this.ipAceptacionDatos = v; }

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion = LocalDateTime.now();

    @OneToMany(mappedBy = "pqrsf", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference(value = "pqrsf-adjuntos")
    private List<PqrsfAdjunto> adjuntos = new ArrayList<>();

    @OneToMany(mappedBy = "pqrsf", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference(value = "pqrsf-trazas")
    @OrderBy("fechaRegistro DESC")
    private List<TrazaPqrsf> trazas = new ArrayList<>();

    // ==================== REGLAS DEL PLAZO CON LAS QUE SE RADICÓ ====================
    // Se guardan al radicar: cambiar los tiempos en Configuración no altera las solicitudes que ya existen.
    // Sin plazo guardado (registros anteriores a esta función) se usa la configuración vigente.
    @Column(name = "sla_plazo_horas")
    private Long slaPlazoHoras;

    /** Parte del plazo (0-1) desde la que pasa a «por vencer». */
    @Column(name = "sla_umbral")
    private Double slaUmbral;

    /** Horario laboral («12345|08:00|12:00|14:00|18:00»); null = horas corridas. */
    @Column(name = "sla_jornada", length = 40)
    private String slaJornada;

    public Long getSlaPlazoHoras() { return slaPlazoHoras; }
    public Double getSlaUmbral() { return slaUmbral; }
    public String getSlaJornada() { return slaJornada; }

    public void fijarReglas(co.clinicalhouse.pqrsf.sla.SlaPolicy.Reglas r) {
        this.slaPlazoHoras = r.plazoHoras();
        this.slaUmbral = r.umbral();
        this.slaJornada = r.jornada() == null ? null : r.jornada().codigo();
    }

    public Pqrsf() {}

    @PrePersist
    public void prePersist() {
        if (this.fechaRadicacion == null) this.fechaRadicacion = LocalDateTime.now();
        if (this.fechaActualizacion == null) this.fechaActualizacion = LocalDateTime.now();
        if (this.estado == null) this.estado = "radicado";
    }

    @PreUpdate
    public void preUpdate() {
        this.fechaActualizacion = LocalDateTime.now();
    }

    // Getters y Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getConsecutivo() { return consecutivo; }
    public void setConsecutivo(String consecutivo) { this.consecutivo = consecutivo; }

    public LocalDate getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDate fechaRecepcion) { this.fechaRecepcion = fechaRecepcion; }

    /** Desde cuándo corre el plazo: la fecha del correo o, en las demás, la de radicación. */
    public LocalDateTime getInicioPlazo() { return inicioPlazo != null ? inicioPlazo : fechaRadicacion; }
    public void setInicioPlazo(LocalDateTime inicioPlazo) { this.inicioPlazo = inicioPlazo; }

    public LocalDateTime getFechaRadicacion() { return fechaRadicacion; }
    public void setFechaRadicacion(LocalDateTime fechaRadicacion) { this.fechaRadicacion = fechaRadicacion; }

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

    public String getTipoSolicitud() { return tipoSolicitud; }
    public void setTipoSolicitud(String tipoSolicitud) { this.tipoSolicitud = tipoSolicitud; }

    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }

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

    public String getRespTelefonoFijo() { return respTelefonoFijo; }
    public void setRespTelefonoFijo(String respTelefonoFijo) { this.respTelefonoFijo = respTelefonoFijo; }

    public String getRespCorreo() { return respCorreo; }
    public void setRespCorreo(String respCorreo) { this.respCorreo = respCorreo; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public String getResponsableAsignado() { return responsableAsignado; }
    public void setResponsableAsignado(String responsableAsignado) { this.responsableAsignado = responsableAsignado; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }
    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }

    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }

    public List<PqrsfAdjunto> getAdjuntos() { return adjuntos; }
    public void setAdjuntos(List<PqrsfAdjunto> adjuntos) { this.adjuntos = adjuntos; }

    public List<TrazaPqrsf> getTrazas() { return trazas; }
    public void setTrazas(List<TrazaPqrsf> trazas) { this.trazas = trazas; }

    public void addAdjunto(PqrsfAdjunto adjunto) {
        adjuntos.add(adjunto);
        adjunto.setPqrsf(this);
    }

    public void addTraza(TrazaPqrsf traza) {
        trazas.add(traza);
        traza.setPqrsf(this);
    }
}
