package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Movimiento en la trazabilidad de una tutela. */
@Entity
@Table(name = "tutela_trazas")
public class TutelaTraza {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "tutela_id", nullable = false)
    private Tutela tutela;

    @Column(name = "estado_anterior", length = 30)
    private String estadoAnterior;

    @Column(name = "estado_nuevo", nullable = false, length = 30)
    private String estadoNuevo;

    @Column(columnDefinition = "TEXT")
    private String observacion;

    @Column(name = "usuario_responsable", nullable = false, length = 150)
    private String usuarioResponsable;

    @Column(name = "fecha_registro", nullable = false, updatable = false)
    private LocalDateTime fechaRegistro = LocalDateTime.now();

    /** Lo que se le envió al juzgado o al ente, completo (solo en las respuestas por correo). */
    @Column(name = "correo_destino", length = 1000)
    private String correoDestino;

    @Column(length = 300)
    private String asunto;

    @Column(columnDefinition = "TEXT")
    private String mensaje;

    public TutelaTraza() {}

    public TutelaTraza(String estadoAnterior, String estadoNuevo, String observacion, String usuarioResponsable) {
        this.estadoAnterior = estadoAnterior;
        this.estadoNuevo = estadoNuevo;
        this.observacion = observacion;
        this.usuarioResponsable = usuarioResponsable;
        this.fechaRegistro = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Tutela getTutela() { return tutela; }
    public void setTutela(Tutela tutela) { this.tutela = tutela; }
    public String getEstadoAnterior() { return estadoAnterior; }
    public String getEstadoNuevo() { return estadoNuevo; }
    public String getObservacion() { return observacion; }
    public String getUsuarioResponsable() { return usuarioResponsable; }
    public LocalDateTime getFechaRegistro() { return fechaRegistro; }

    public String getCorreoDestino() { return correoDestino; }
    public String getAsunto() { return asunto; }
    public String getMensaje() { return mensaje; }

    /** Deja en el movimiento la respuesta que se envió. */
    public TutelaTraza conRespuesta(String correoDestino, String asunto, String mensaje) {
        this.correoDestino = correoDestino;
        this.asunto = asunto;
        this.mensaje = mensaje;
        return this;
    }
}
