package co.clinicalhouse.pqrsf.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "usuarios")
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String nombre;

    @Column(nullable = false, unique = true, length = 150)
    private String correo;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(name = "password_hash", nullable = false, length = 255)
    private String password;

    @Column(nullable = false, length = 40)
    private String rol = "JEFE_SIAU"; // 'SUPER_ADMIN', 'JEFE_SIAU', 'OFICIAL_SIAU'

    @Column(length = 100)
    private String cargo = "Jefe de SIAU";

    @Column(length = 120)
    private String area;

    /**
     * Sedes del usuario (una o varias, p. ej. un coordinador). Solo ve las solicitudes de estas sedes,
     * salvo que su cargo tenga el permiso «Ver todas las sedes» o sea Super Administrador.
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "usuario_sedes", joinColumns = @JoinColumn(name = "usuario_id"))
    @Column(name = "sede", nullable = false, length = 120)
    @OrderColumn(name = "orden")
    private java.util.List<String> sedes = new java.util.ArrayList<>();

    @Column(nullable = false)
    private Boolean activo = true;

    // Firma con la que el funcionario responde al ciudadano por correo. Lo vacío se completa con el
    // nombre y cargo de la cuenta y la dirección y el teléfono institucionales (ver mail/Firma.java).
    @Column(name = "firma_nombre", length = 150)
    private String firmaNombre;

    @Column(name = "firma_cargo", length = 200)
    private String firmaCargo;

    @Column(name = "firma_direccion", length = 200)
    private String firmaDireccion;

    @Column(name = "firma_telefono", length = 100)
    private String firmaTelefono;

    @Column(name = "codigo_recuperacion", length = 10)
    @JsonIgnore
    private String codigoRecuperacion;

    @Column(name = "codigo_expiracion")
    @JsonIgnore
    private LocalDateTime codigoExpiracion;

    @Column(name = "ultimo_acceso")
    private LocalDateTime ultimoAcceso;

    @Column(name = "creado_el", nullable = false, updatable = false)
    private LocalDateTime creadoEl = LocalDateTime.now();

    @Column(name = "actualizado_el", nullable = false)
    private LocalDateTime actualizadoEl = LocalDateTime.now();

    /** Última encuesta de satisfacción que el usuario ya vio (para el indicador de encuestas nuevas). */
    @Column(name = "encuesta_vista_hasta_id")
    @JsonIgnore
    private Long encuestaVistaHastaId;

    public Usuario() {}

    public Usuario(String nombre, String correo, String password, String rol, String cargo) {
        this.nombre = nombre;
        this.correo = correo;
        this.password = password;
        this.rol = rol;
        this.cargo = cargo;
        this.activo = true;
        this.creadoEl = LocalDateTime.now();
        this.actualizadoEl = LocalDateTime.now();
    }

    @PreUpdate
    public void preUpdate() {
        this.actualizadoEl = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getRol() { return rol; }
    public void setRol(String rol) { this.rol = rol; }

    public String getCargo() { return cargo; }
    public void setCargo(String cargo) { this.cargo = cargo; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }

    public java.util.List<String> getSedes() { return sedes; }
    public void setSedes(java.util.List<String> sedes) {
        this.sedes.clear();
        if (sedes != null) this.sedes.addAll(sedes);
    }

    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }

    public String getFirmaNombre() { return firmaNombre; }
    public void setFirmaNombre(String firmaNombre) { this.firmaNombre = firmaNombre; }

    public String getFirmaCargo() { return firmaCargo; }
    public void setFirmaCargo(String firmaCargo) { this.firmaCargo = firmaCargo; }

    public String getFirmaDireccion() { return firmaDireccion; }
    public void setFirmaDireccion(String firmaDireccion) { this.firmaDireccion = firmaDireccion; }

    public String getFirmaTelefono() { return firmaTelefono; }
    public void setFirmaTelefono(String firmaTelefono) { this.firmaTelefono = firmaTelefono; }

    /** Firma efectiva (lo configurado + valores predeterminados), para la vista previa del panel. */
    @Transient
    public java.util.Map<String, String> getFirmaEfectiva() {
        co.clinicalhouse.pqrsf.mail.Firma f = co.clinicalhouse.pqrsf.mail.Firma.de(this);
        return java.util.Map.of("nombre", f.nombre(), "cargo", f.cargo(), "direccion", f.direccion(), "telefono", f.telefono());
    }

    public String getCodigoRecuperacion() { return codigoRecuperacion; }
    public void setCodigoRecuperacion(String codigoRecuperacion) { this.codigoRecuperacion = codigoRecuperacion; }

    public LocalDateTime getCodigoExpiracion() { return codigoExpiracion; }
    public void setCodigoExpiracion(LocalDateTime codigoExpiracion) { this.codigoExpiracion = codigoExpiracion; }

    public LocalDateTime getUltimoAcceso() { return ultimoAcceso; }
    public void setUltimoAcceso(LocalDateTime ultimoAcceso) { this.ultimoAcceso = ultimoAcceso; }

    public LocalDateTime getCreadoEl() { return creadoEl; }
    public void setCreadoEl(LocalDateTime creadoEl) { this.creadoEl = creadoEl; }

    public LocalDateTime getActualizadoEl() { return actualizadoEl; }
    public void setActualizadoEl(LocalDateTime actualizadoEl) { this.actualizadoEl = actualizadoEl; }

    /** Última vez que abrió la campanilla: lo posterior se muestra como no leído. */
    @Column(name = "notificaciones_vistas_el")
    @JsonIgnore
    private LocalDateTime notificacionesVistasEl;

    public LocalDateTime getNotificacionesVistasEl() { return notificacionesVistasEl; }

    public Long getEncuestaVistaHastaId() { return encuestaVistaHastaId; }
    public void setEncuestaVistaHastaId(Long encuestaVistaHastaId) { this.encuestaVistaHastaId = encuestaVistaHastaId; }
}
