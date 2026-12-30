package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Documento soporte de una solicitud de reintegro (cédula, RUT, soporte de pago, poder, certificación bancaria). */
@Entity
@Table(name = "reintegro_adjuntos")
public class ReintegroAdjunto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reintegro_id", nullable = false)
    private Reintegro reintegro;

    /** Archivo que envió un funcionario al solucionar (los demás los aportó el solicitante). */
    public static final String RESPUESTA = "RESPUESTA";

    /** CEDULA | RUT | SOPORTE_PAGO | PODER | CERTIFICACION_BANCARIA | RESPUESTA */
    @Column(name = "tipo_documento", nullable = false, length = 40)
    private String tipoDocumento;

    @Column(name = "nombre_original", nullable = false)
    private String nombreOriginal;

    @Column(name = "nombre_almacenado", nullable = false, unique = true)
    private String nombreAlmacenado;

    @Column(name = "ruta_almacenamiento", nullable = false, length = 500)
    private String rutaAlmacenamiento;

    @Column(name = "tipo_mime", nullable = false, length = 120)
    private String tipoMime;

    @Column(name = "tamano_bytes", nullable = false)
    private Long tamanoBytes;

    @Column(name = "subido_el", nullable = false, updatable = false)
    private LocalDateTime subidoEl = LocalDateTime.now();

    public ReintegroAdjunto() {}

    public ReintegroAdjunto(String tipoDocumento, String nombreOriginal, String nombreAlmacenado,
                            String rutaAlmacenamiento, String tipoMime, Long tamanoBytes) {
        this.tipoDocumento = tipoDocumento;
        this.nombreOriginal = nombreOriginal;
        this.nombreAlmacenado = nombreAlmacenado;
        this.rutaAlmacenamiento = rutaAlmacenamiento;
        this.tipoMime = tipoMime;
        this.tamanoBytes = tamanoBytes;
    }

    public Long getId() { return id; }
    public Reintegro getReintegro() { return reintegro; }
    public void setReintegro(Reintegro reintegro) { this.reintegro = reintegro; }
    public String getTipoDocumento() { return tipoDocumento; }
    public String getNombreOriginal() { return nombreOriginal; }
    public String getNombreAlmacenado() { return nombreAlmacenado; }
    public String getRutaAlmacenamiento() { return rutaAlmacenamiento; }
    public String getTipoMime() { return tipoMime; }
    public Long getTamanoBytes() { return tamanoBytes; }
    public LocalDateTime getSubidoEl() { return subidoEl; }
}
