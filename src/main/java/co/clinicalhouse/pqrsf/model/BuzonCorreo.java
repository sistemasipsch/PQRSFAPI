package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

/** Hasta qué correo va la revisión de cada buzón. Los que ya estaban al activarla no se revisan. */
@Entity
@Table(name = "buzones_correo")
public class BuzonCorreo {

    @Id
    @Column(length = 150)
    private String cuenta;

    /** Numeración del buzón (UIDVALIDITY): si el servidor la cambia, los números anteriores ya no sirven. */
    @Column(name = "serie_uid", nullable = false)
    private long serieUid;

    @Column(name = "ultimo_uid", nullable = false)
    private long ultimoUid;

    @Column(name = "activado_el", nullable = false)
    private LocalDateTime activadoEl = LocalDateTime.now();

    protected BuzonCorreo() {}

    public BuzonCorreo(String cuenta, long serieUid, long ultimoUid) {
        this.cuenta = cuenta;
        this.serieUid = serieUid;
        this.ultimoUid = ultimoUid;
    }

    public String getCuenta() { return cuenta; }
    public long getSerieUid() { return serieUid; }
    public long getUltimoUid() { return ultimoUid; }
    public void setUltimoUid(long v) { this.ultimoUid = v; }
    public LocalDateTime getActivadoEl() { return activadoEl; }
}
