package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/**
 * Aviso del semáforo ya enviado por correo. Con estos registros se sabe qué avisos ya recibió cada persona
 * sin cambiar de estado, y se evita repetir el aviso de «vencida».
 */
@Entity
@Table(name = "alertas_sla", indexes = @Index(name = "idx_alertas_sla_pqrsf", columnList = "pqrsf_id"))
public class AlertaSla {

    public enum Tipo { POR_VENCER, VENCIDA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pqrsf_id", nullable = false)
    private Long pqrsfId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Tipo tipo;

    /** 1 = primer aviso (encargado), 2 = segundo (encargado y jefe), 3 = se venció (los dos). Null en los avisos anteriores a este esquema. */
    private Integer aviso;

    /** Correo al que se envió, en minúsculas. */
    @Column(nullable = false, length = 150)
    private String destinatario;

    /** Estado de la solicitud al enviar el aviso. */
    @Column(nullable = false, length = 30)
    private String estado;

    @Column(name = "enviada_el", nullable = false)
    private LocalDateTime enviadaEl = LocalDateTime.now();

    protected AlertaSla() {}

    public AlertaSla(Long pqrsfId, Tipo tipo, int aviso, String destinatario, String estado) {
        this.pqrsfId = pqrsfId;
        this.tipo = tipo;
        this.aviso = aviso;
        this.destinatario = destinatario;
        this.estado = estado;
    }

    public Long getId() { return id; }
    public Long getPqrsfId() { return pqrsfId; }
    public Tipo getTipo() { return tipo; }
    public Integer getAviso() { return aviso; }
    public String getDestinatario() { return destinatario; }
    public String getEstado() { return estado; }
    public LocalDateTime getEnviadaEl() { return enviadaEl; }
}
