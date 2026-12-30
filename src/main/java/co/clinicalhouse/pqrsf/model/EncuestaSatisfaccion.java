package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Encuesta de satisfacción sobre la atención ambulatoria y domiciliaria, diligenciada desde el formulario público (/satisfaccion).
 * Las calificaciones se guardan con el texto exacto de la opción elegida (p. ej. "muy bueno", "probablemente si").
 */
@Entity
@Table(name = "encuestas_satisfaccion", indexes = {
        @Index(name = "idx_encuesta_fecha", columnList = "fecha_registro")
})
public class EncuestaSatisfaccion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Número de la encuesta: CH-SAT-AAAA-00001. */
    @Column(unique = true, length = 255)
    private String consecutivo;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private LocalDateTime fechaRegistro;

    // Datos del paciente y de la atención
    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "primerApellido", column = @Column(name = "paciente_primer_apellido", length = 60)),
            @AttributeOverride(name = "segundoApellido", column = @Column(name = "paciente_segundo_apellido", length = 60)),
            @AttributeOverride(name = "primerNombre", column = @Column(name = "paciente_primer_nombre", length = 60)),
            @AttributeOverride(name = "segundoNombre", column = @Column(name = "paciente_segundo_nombre", length = 60))
    })
    private NombrePersona paciente;

    /** Nombre completo armado con las partes (para búsquedas, listados y exportación). */
    @Column(name = "paciente_nombre", nullable = false, length = 200)
    private String pacienteNombre;

    @Column(name = "tipo_documento", length = 60)
    private String tipoDocumento;

    @Column(nullable = false, length = 30)
    private String documento;

    @Column(nullable = false, length = 20)
    private String telefono;

    @Column(nullable = false, length = 150)
    private String entidad;

    @Column(nullable = false, length = 150)
    private String sede;

    @Column(nullable = false, length = 150)
    private String servicio;

    @Column(nullable = false, length = 200)
    private String profesional;

    // Calificaciones
    /** ¿Cómo califica la atención recibida por parte del personal asistencial? (primera vez) */
    @Column(name = "atencion_asistencial", nullable = false, length = 30)
    private String atencionAsistencial;

    /** ¿Cómo califica la atención recibida por parte del personal asistencial? (segunda vez, tal como está en el formato) */
    @Column(name = "atencion_asistencial_2", nullable = false, length = 30)
    private String atencionAsistencial2;

    /** Canales de acceso a los servicios (opcional en el formato). */
    @Column(length = 30)
    private String canales;

    @Column(name = "experiencia_global", nullable = false, length = 30)
    private String experienciaGlobal;

    @Column(nullable = false, length = 30)
    private String recomendaria;

    // Preguntas abiertas
    @Column(name = "servicio_mejorar", nullable = false, columnDefinition = "TEXT")
    private String servicioMejorar;

    @Column(columnDefinition = "TEXT")
    private String expectativas;

    @Column(name = "acepta_tratamiento_datos", nullable = false)
    private Boolean aceptaTratamientoDatos = false;

    @Column(name = "ip_origen", length = 60)
    private String ipOrigen;

    // ==================== ORIGEN DE LA RADICACIÓN ====================
    /** WEB = formulario público; MANUAL = la registró un funcionario en el panel. Null en registros antiguos (= WEB). */
    @Column(length = 20)
    private String origen;

    /** Funcionario que la registró (solo MANUAL). El nombre se guarda para conservarlo si la cuenta cambia. */
    @Column(name = "radicado_por", length = 150)
    private String radicadoPor;

    @Column(name = "radicado_por_nombre", length = 120)
    private String radicadoPorNombre;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getConsecutivo() { return consecutivo; }
    public void setConsecutivo(String consecutivo) { this.consecutivo = consecutivo; }
    public LocalDateTime getFechaRegistro() { return fechaRegistro; }
    public void setFechaRegistro(LocalDateTime fechaRegistro) { this.fechaRegistro = fechaRegistro; }
    public NombrePersona getPaciente() { return paciente; }
    public void setPaciente(NombrePersona paciente) {
        this.paciente = paciente;
        this.pacienteNombre = paciente == null ? null : paciente.completo();
    }
    public String getPacienteNombre() { return pacienteNombre; }
    public String getTipoDocumento() { return tipoDocumento; }
    public void setTipoDocumento(String tipoDocumento) { this.tipoDocumento = tipoDocumento; }
    public String getDocumento() { return documento; }
    public void setDocumento(String documento) { this.documento = documento; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String telefono) { this.telefono = telefono; }
    public String getEntidad() { return entidad; }
    public void setEntidad(String entidad) { this.entidad = entidad; }
    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
    public String getServicio() { return servicio; }
    public void setServicio(String servicio) { this.servicio = servicio; }
    public String getProfesional() { return profesional; }
    public void setProfesional(String profesional) { this.profesional = profesional; }
    public String getAtencionAsistencial() { return atencionAsistencial; }
    public void setAtencionAsistencial(String v) { this.atencionAsistencial = v; }
    public String getAtencionAsistencial2() { return atencionAsistencial2; }
    public void setAtencionAsistencial2(String v) { this.atencionAsistencial2 = v; }
    public String getCanales() { return canales; }
    public void setCanales(String canales) { this.canales = canales; }
    public String getExperienciaGlobal() { return experienciaGlobal; }
    public void setExperienciaGlobal(String v) { this.experienciaGlobal = v; }
    public String getRecomendaria() { return recomendaria; }
    public void setRecomendaria(String recomendaria) { this.recomendaria = recomendaria; }
    public String getServicioMejorar() { return servicioMejorar; }
    public void setServicioMejorar(String servicioMejorar) { this.servicioMejorar = servicioMejorar; }
    public String getExpectativas() { return expectativas; }
    public void setExpectativas(String expectativas) { this.expectativas = expectativas; }
    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public String getOrigen() { return origen == null ? Pqrsf.ORIGEN_WEB : origen; }
    public void setOrigen(String origen) { this.origen = origen; }
    public String getRadicadoPor() { return radicadoPor; }
    public void setRadicadoPor(String v) { this.radicadoPor = v; }
    public String getRadicadoPorNombre() { return radicadoPorNombre; }
    public void setRadicadoPorNombre(String v) { this.radicadoPorNombre = v; }
    public String getIpOrigen() { return ipOrigen; }
    public void setIpOrigen(String ipOrigen) { this.ipOrigen = ipOrigen; }
}
