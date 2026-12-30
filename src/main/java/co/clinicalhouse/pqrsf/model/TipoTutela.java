package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Catálogo de lo que llega de los juzgados y de los entes de control (Configuración → Tipos de tutela). */
@Entity
@Table(name = "tipos_tutela")
public class TipoTutela {

    public static final String TUTELA = "TUTELA";
    public static final String ENTE_CONTROL = "ENTE_CONTROL";
    public static final String HORAS = "HORAS";
    public static final String DIAS_HABILES = "DIAS_HABILES";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String nombre;

    /** TUTELA (la envía un juzgado) | ENTE_CONTROL. */
    @Column(nullable = false, length = 20)
    private String clase;

    @Column(length = 255)
    private String descripcion;

    /** Con qué se reconoce en los correos, separado por comas. Una sola palabra se busca en el asunto; una frase, también en el contenido. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String palabras = "";

    /** Término para responder cuando el documento no dice otro. */
    @Column(nullable = false)
    private Integer plazo;

    /** HORAS (corridas) | DIAS_HABILES. */
    @Column(nullable = false, length = 20)
    private String unidad;

    /** Si un correo coincide con varios tipos, gana el de menor orden: los específicos van antes que el general. */
    @Column(nullable = false)
    private Integer orden;

    @Column(nullable = false)
    private Boolean activo = true;

    @Column(name = "creado_el", nullable = false, updatable = false)
    private LocalDateTime creadoEl = LocalDateTime.now();

    public TipoTutela() {}

    public TipoTutela(String nombre, String clase, String descripcion, String palabras, int plazo, String unidad, int orden) {
        this.nombre = nombre;
        this.clase = clase;
        this.descripcion = descripcion;
        this.palabras = palabras;
        this.plazo = plazo;
        this.unidad = unidad;
        this.orden = orden;
    }

    public Long getId() { return id; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getClase() { return clase; }
    public void setClase(String clase) { this.clase = clase; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String getPalabras() { return palabras; }
    public void setPalabras(String palabras) { this.palabras = palabras; }
    public Integer getPlazo() { return plazo; }
    public void setPlazo(Integer plazo) { this.plazo = plazo; }
    public String getUnidad() { return unidad; }
    public void setUnidad(String unidad) { this.unidad = unidad; }
    public Integer getOrden() { return orden; }
    public void setOrden(Integer orden) { this.orden = orden; }
    public Boolean getActivo() { return activo; }
    public void setActivo(Boolean activo) { this.activo = activo; }
    public LocalDateTime getCreadoEl() { return creadoEl; }
}
