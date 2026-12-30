package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Respuesta de la encuesta de satisfacción de servicios: la que se llena en Google Forms desde el QR de las tarjetas.
 * Es otra encuesta, distinta de {@link EncuestaSatisfaccion}. Son decenas de miles: se guardan y se consultan con JDBC
 * ({@code EncuestaServicioService}); esta clase solo define la tabla.
 */
@Entity
@Table(name = "encuestas_servicios", indexes = {
        @Index(name = "idx_encuestas_servicios_fecha", columnList = "fecha"),
        @Index(name = "idx_encuestas_servicios_sede", columnList = "sede")})
public class EncuestaServicio {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Huella de la marca temporal y el documento: la misma respuesta no entra dos veces aunque se suba el archivo otra vez. */
    @Column(nullable = false, unique = true, length = 64)
    private String clave;

    @Column(nullable = false)
    private LocalDateTime fecha;

    @Column(length = 200)
    private String paciente;

    @Column(length = 60)
    private String documento;

    @Column(length = 60)
    private String telefono;

    @Column(length = 150)
    private String aseguradora;

    @Column(length = 150)
    private String sede;

    @Column(length = 200)
    private String servicio;

    /** Como lo escribieron. */
    @Column(length = 500)
    private String profesional;

    /** En mayúsculas y sin tildes ni signos, para contar juntas las formas de escribir el mismo nombre. */
    @Column(name = "profesional_grupo", length = 120)
    private String profesionalGrupo;

    @Column(length = 500)
    private String responsable;

    @Column(name = "responsable_grupo", length = 120)
    private String responsableGrupo;

    // Respuestas, en minúsculas: «muy buena», «por mejorar», «definitivamente si»…
    @Column(length = 40)
    private String atencion;

    @Column(length = 40)
    private String oportunidad;

    @Column(length = 40)
    private String canales;

    @Column(length = 40)
    private String experiencia;

    @Column(length = 40)
    private String recomendaria;

    @Column(columnDefinition = "TEXT")
    private String mejorar;

    @Column(columnDefinition = "TEXT")
    private String gusta;

    @Column(name = "cargado_el", nullable = false)
    private LocalDateTime cargadoEl;
}
