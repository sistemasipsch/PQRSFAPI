package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Libro de salidas: todo lo que lleva un consecutivo CH-AAAA-0001. Las respuestas con las que se solucionan las PQRSF y los reintegros,
 * y las solicitudes internas (oficios a otras entidades), comparten la numeración: por eso están en una sola tabla.
 */
@Entity
@Table(name = "salidas")
public class Salida {

    public static final String INTERNA = "INTERNA";
    public static final String PQRSF = "PQRSF";
    public static final String REINTEGRO = "REINTEGRO";
    public static final String TUTELA = "TUTELA";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 255)
    private String consecutivo;

    /** INTERNA | PQRSF | REINTEGRO (las dos últimas: respuesta a esa solicitud). */
    @Column(nullable = false, length = 20)
    private String tipo;

    /** Radicado de la PQRSF o el reintegro que se respondió; null en las internas. */
    @Column(length = 255)
    private String radicado;

    @Column(length = 120)
    private String sede;

    /** Entidad a la que se dirige (solo internas). */
    @Column(length = 200)
    private String entidad;

    @Column(name = "dirigido_a", length = 200)
    private String dirigidoA;

    /** Uno o varios, separados por coma. */
    @Column(name = "correo_destino", length = 1000)
    private String correoDestino;

    @Column(length = 1000)
    private String copia;

    @Column(nullable = false, length = 300)
    private String asunto;

    @Column(columnDefinition = "TEXT")
    private String mensaje;

    @Column(nullable = false, updatable = false)
    private LocalDateTime fecha = LocalDateTime.now();

    @Column(nullable = false, length = 150)
    private String usuario;

    @Column(name = "usuario_nombre", length = 200)
    private String usuarioNombre;

    /** Solo internas: false = el correo del sistema estaba apagado y no salió. */
    private Boolean enviado;

    @OneToMany(mappedBy = "salida", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<SalidaAdjunto> adjuntos = new ArrayList<>();

    protected Salida() {}

    public Salida(String consecutivo, String tipo, String radicado, String sede, String asunto, String usuario, String usuarioNombre) {
        this.consecutivo = consecutivo;
        this.tipo = tipo;
        this.radicado = radicado;
        this.sede = sede;
        this.asunto = asunto;
        this.usuario = usuario;
        this.usuarioNombre = usuarioNombre;
    }

    public void addAdjunto(SalidaAdjunto a) {
        adjuntos.add(a);
        a.setSalida(this);
    }

    public Long getId() { return id; }
    public String getConsecutivo() { return consecutivo; }
    public String getTipo() { return tipo; }
    public String getRadicado() { return radicado; }
    public String getSede() { return sede; }
    public String getEntidad() { return entidad; }
    public void setEntidad(String entidad) { this.entidad = entidad; }
    public String getDirigidoA() { return dirigidoA; }
    public void setDirigidoA(String dirigidoA) { this.dirigidoA = dirigidoA; }
    public String getCorreoDestino() { return correoDestino; }
    public void setCorreoDestino(String correoDestino) { this.correoDestino = correoDestino; }
    public String getCopia() { return copia; }
    public void setCopia(String copia) { this.copia = copia; }
    public String getAsunto() { return asunto; }
    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }
    public LocalDateTime getFecha() { return fecha; }
    public String getUsuario() { return usuario; }
    public String getUsuarioNombre() { return usuarioNombre; }
    public Boolean getEnviado() { return enviado; }
    public void setEnviado(Boolean enviado) { this.enviado = enviado; }
    public List<SalidaAdjunto> getAdjuntos() { return adjuntos; }
}
