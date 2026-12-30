package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Posible PQRSF que llegó al buzón de la jefe. Espera a que ella la acepte (se radica y se responde con el número) o la
 * rechace (queda como «Cancelada», de donde se puede devolver a la espera).
 */
@Entity
@Table(name = "solicitudes_correo", indexes = @Index(name = "idx_solicitudes_correo_estado", columnList = "estado"))
public class SolicitudCorreo {

    public static final String PENDIENTE = "PENDIENTE";
    public static final String ACEPTADA = "ACEPTADA";
    public static final String RECHAZADA = "RECHAZADA";

    /** Archivo del correo, guardado en la carpeta de adjuntos. */
    @Embeddable
    public record Adjunto(
            @Column(name = "nombre_original", nullable = false) String nombreOriginal,
            @Column(name = "nombre_almacenado", nullable = false) String nombreAlmacenado,
            @Column(name = "tipo_mime", nullable = false, length = 120) String tipoMime,
            @Column(name = "tamano_bytes", nullable = false) long tamanoBytes) {}

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Identificador único que trae cada correo (Message-ID). */
    @Column(name = "mensaje_id", nullable = false, unique = true, length = 300)
    private String mensajeId;

    @Column(nullable = false, length = 150)
    private String remitente;

    @Column(name = "nombre_remitente", length = 150)
    private String nombreRemitente;

    @Column(nullable = false, length = 300)
    private String asunto;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String mensaje;

    @Column(name = "recibido_el", nullable = false)
    private LocalDateTime recibidoEl;

    @Column(nullable = false, length = 20)
    private String estado = PENDIENTE;

    /** Por qué se cree que es una PQRSF: palabras, frases o formato encontrados. */
    @Column(nullable = false, length = 500)
    private String motivo;

    /** Datos del formulario que se leyeron del correo y sus adjuntos (JSON: campo de PqrsfRequestDTO → valor). */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String datos;

    /** Datos obligatorios que no venían (JSON: lista). */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String faltantes;

    /** Aclaraciones, p. ej. adjuntos que no se pudieron leer (JSON: lista). */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String notas;

    /** Campos que corrigió un funcionario (JSON: lista): volver a leer el correo no los cambia. NULL = ninguno. */
    @Column(columnDefinition = "TEXT")
    private String corregidos;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "solicitudes_correo_adjuntos", joinColumns = @JoinColumn(name = "solicitud_id"))
    @OrderColumn(name = "orden")
    private List<Adjunto> adjuntos = new ArrayList<>();

    /** Quién la aceptó o la rechazó. */
    @Column(name = "resuelta_por", length = 150)
    private String resueltaPor;

    @Column(name = "resuelta_el")
    private LocalDateTime resueltaEl;

    @Column(name = "motivo_rechazo", length = 500)
    private String motivoRechazo;

    /** Lo que se le escribió a la persona al cancelar su solicitud. NULL = no se le escribió. */
    @Column(name = "correo_cancelacion", columnDefinition = "TEXT")
    private String correoCancelacion;

    @Column(length = 255)
    private String consecutivo;

    /** Ente de control que la envía (Supersalud, Personería…); null si la envía una persona. */
    @Column(name = "ente_control", length = 150)
    private String enteControl;

    protected SolicitudCorreo() {}

    public SolicitudCorreo(String mensajeId, String remitente, String nombreRemitente, String asunto, String mensaje,
                           LocalDateTime recibidoEl, String motivo, String datos, String faltantes, String notas, List<Adjunto> adjuntos, String enteControl) {
        this.mensajeId = mensajeId;
        this.remitente = remitente;
        this.nombreRemitente = nombreRemitente;
        this.asunto = asunto;
        this.mensaje = mensaje;
        this.recibidoEl = recibidoEl;
        this.motivo = motivo;
        this.datos = datos;
        this.faltantes = faltantes;
        this.notas = notas;
        this.adjuntos.addAll(adjuntos);
        this.enteControl = enteControl;
    }

    /** Cambia de estado y deja constancia de quién lo hizo (al devolverla a la espera se borra lo anterior). */
    public void resolver(String estado, String usuario, String motivoRechazo, String consecutivo) {
        boolean espera = PENDIENTE.equals(estado);
        this.estado = estado;
        this.resueltaPor = espera ? null : usuario;
        this.resueltaEl = espera ? null : LocalDateTime.now();
        this.motivoRechazo = motivoRechazo;
        this.consecutivo = consecutivo;
        this.correoCancelacion = null;
    }

    public void setCorreoCancelacion(String correoCancelacion) { this.correoCancelacion = correoCancelacion; }
    public String getCorreoCancelacion() { return correoCancelacion; }

    /** Reemplaza lo que se había entendido del correo. */
    public void actualizarLectura(String motivo, String datos, String faltantes, String notas, String enteControl) {
        this.enteControl = enteControl;
        this.motivo = motivo;
        this.datos = datos;
        this.faltantes = faltantes;
        this.notas = notas;
    }

    /** Lo que un funcionario corrigió o completó antes de aceptarla. */
    public void corregir(String datos, String faltantes, String notas, String corregidos) {
        this.datos = datos;
        this.faltantes = faltantes;
        this.notas = notas;
        this.corregidos = corregidos;
    }

    public String getCorregidos() { return corregidos; }
    public Long getId() { return id; }
    public String getMensajeId() { return mensajeId; }
    public String getRemitente() { return remitente; }
    public String getNombreRemitente() { return nombreRemitente; }
    public String getAsunto() { return asunto; }
    public String getMensaje() { return mensaje; }
    public LocalDateTime getRecibidoEl() { return recibidoEl; }
    public String getEstado() { return estado; }
    public String getMotivo() { return motivo; }
    public String getDatos() { return datos; }
    public String getFaltantes() { return faltantes; }
    public String getNotas() { return notas; }
    public List<Adjunto> getAdjuntos() { return adjuntos; }
    public String getResueltaPor() { return resueltaPor; }
    public LocalDateTime getResueltaEl() { return resueltaEl; }
    public String getMotivoRechazo() { return motivoRechazo; }
    public String getConsecutivo() { return consecutivo; }
    public String getEnteControl() { return enteControl; }
    public void setEnteControl(String enteControl) { this.enteControl = enteControl == null || enteControl.isBlank() ? null : enteControl; }
}
