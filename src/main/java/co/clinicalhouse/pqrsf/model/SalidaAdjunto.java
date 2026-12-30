package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

/** Archivo enviado con una solicitud interna. */
@Entity
@Table(name = "salida_adjuntos")
public class SalidaAdjunto {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salida_id", nullable = false)
    private Salida salida;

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

    protected SalidaAdjunto() {}

    public SalidaAdjunto(String nombreOriginal, String nombreAlmacenado, String rutaAlmacenamiento, String tipoMime, Long tamanoBytes) {
        this.nombreOriginal = nombreOriginal;
        this.nombreAlmacenado = nombreAlmacenado;
        this.rutaAlmacenamiento = rutaAlmacenamiento;
        this.tipoMime = tipoMime;
        this.tamanoBytes = tamanoBytes;
    }

    public Long getId() { return id; }
    public Salida getSalida() { return salida; }
    void setSalida(Salida salida) { this.salida = salida; }
    public String getNombreOriginal() { return nombreOriginal; }
    public String getNombreAlmacenado() { return nombreAlmacenado; }
    public String getRutaAlmacenamiento() { return rutaAlmacenamiento; }
    public String getTipoMime() { return tipoMime; }
    public Long getTamanoBytes() { return tamanoBytes; }
}
