package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Correo del buzón de la jefe que el sistema ya revisó, para no radicarlo dos veces.
 * De los que no son PQRSF no se guarda ni el asunto ni el contenido.
 */
@Entity
@Table(name = "correos_revisados", uniqueConstraints = @UniqueConstraint(name = "uk_correos_revisados_mensaje", columnNames = "mensaje_id"))
public class CorreoRevisado {

    public enum Resultado { RADICADO, SIN_COINCIDENCIA, OMITIDO, ERROR }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador único que trae cada correo (Message-ID). */
    @Column(name = "mensaje_id", nullable = false, length = 300)
    private String mensajeId;

    @Column(nullable = false, length = 150)
    private String remitente;

    @Column(length = 300)
    private String asunto;

    @Column(name = "recibido_el", nullable = false)
    private LocalDateTime recibidoEl;

    @Column(name = "revisado_el", nullable = false)
    private LocalDateTime revisadoEl = LocalDateTime.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Resultado resultado;

    /** Palabras del vocabulario que se encontraron, o el motivo por el que no se radicó. */
    @Column(length = 500)
    private String detalle;

    /** Radicado que se generó. */
    @Column(length = 255)
    private String consecutivo;

    protected CorreoRevisado() {}

    public CorreoRevisado(String mensajeId, String remitente, String asunto, LocalDateTime recibidoEl, Resultado resultado,
                          String detalle, String consecutivo) {
        this.mensajeId = mensajeId;
        this.remitente = remitente;
        this.asunto = asunto;
        this.recibidoEl = recibidoEl;
        this.resultado = resultado;
        this.detalle = detalle;
        this.consecutivo = consecutivo;
    }

    public Long getId() { return id; }
    public String getMensajeId() { return mensajeId; }
    public String getRemitente() { return remitente; }
    public String getAsunto() { return asunto; }
    public LocalDateTime getRecibidoEl() { return recibidoEl; }
    public LocalDateTime getRevisadoEl() { return revisadoEl; }
    public Resultado getResultado() { return resultado; }
    public String getDetalle() { return detalle; }
    public String getConsecutivo() { return consecutivo; }
}
