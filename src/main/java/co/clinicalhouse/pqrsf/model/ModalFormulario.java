package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Modal informativo (imagen) que se muestra al abrir un formulario público, antes de la
 * autorización de tratamiento de datos.
 * <ul>
 *   <li>Inhabilitar es el borrado lógico: el modal queda guardado para volver a usarlo.</li>
 *   <li>Eliminar lo borra por completo: la imagen (tabla modal_imagenes) se borra en cascada.</li>
 *   <li>Cada formulario tiene como máximo un modal habilitado general y uno por sede.</li>
 * </ul>
 * La imagen en base64 está en otra tabla para que los listados no la carguen.
 */
@Entity
@Table(name = "modales", indexes = {
        @Index(name = "idx_modal_formulario_activo", columnList = "formulario, activo")
})
public class ModalFormulario {

    /** Formularios públicos donde se puede mostrar un modal (mismo nombre que su ruta). */
    public static final java.util.List<String> FORMULARIOS = java.util.List.of("PQRSF", "REINTEGROS", "SATISFACCION");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String titulo;

    /** PQRSF, REINTEGROS o SATISFACCION. */
    @Column(nullable = false, length = 20)
    private String formulario;

    /** Sede en la que se muestra; null = general, para todas. */
    @Column(length = 120)
    private String sede;

    /** Ancho del modal en pantalla, en porcentaje del ancho de la ventana (30 a 100). */
    @Column(name = "ancho_porcentaje", nullable = false)
    private Integer anchoPorcentaje = 60;

    @Column(nullable = false)
    private Boolean activo = false;

    @Column(name = "nombre_archivo", length = 200)
    private String nombreArchivo;

    @Column(name = "tipo_mime", nullable = false, length = 40)
    private String tipoMime;

    @Column(name = "tamano_bytes", nullable = false)
    private Long tamanoBytes;

    @Column(name = "creado_por", length = 150)
    private String creadoPor;

    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion = LocalDateTime.now();

    @Column(name = "actualizado_por", length = 150)
    private String actualizadoPor;

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getFormulario() { return formulario; }
    public void setFormulario(String formulario) { this.formulario = formulario; }
    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
    public Integer getAnchoPorcentaje() { return anchoPorcentaje; }
    public void setAnchoPorcentaje(Integer anchoPorcentaje) { this.anchoPorcentaje = anchoPorcentaje; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
    public String getNombreArchivo() { return nombreArchivo; }
    public void setNombreArchivo(String nombreArchivo) { this.nombreArchivo = nombreArchivo; }
    public String getTipoMime() { return tipoMime; }
    public void setTipoMime(String tipoMime) { this.tipoMime = tipoMime; }
    public Long getTamanoBytes() { return tamanoBytes; }
    public void setTamanoBytes(Long tamanoBytes) { this.tamanoBytes = tamanoBytes; }
    public String getCreadoPor() { return creadoPor; }
    public void setCreadoPor(String creadoPor) { this.creadoPor = creadoPor; }
    public LocalDateTime getFechaCreacion() { return fechaCreacion; }
    public void setFechaCreacion(LocalDateTime fechaCreacion) { this.fechaCreacion = fechaCreacion; }
    public String getActualizadoPor() { return actualizadoPor; }
    public void setActualizadoPor(String actualizadoPor) { this.actualizadoPor = actualizadoPor; }
    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }
}
