package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/** Tarjeta con el código QR de la encuesta de satisfacción de servicios (Configuración → Tarjeta QR). Hay una sola: la de id 1. */
@Entity
@Table(name = "tarjeta_qr")
public class TarjetaQr {

    public static final long UNICA = 1L;

    @Id
    private Long id = UNICA;

    /** Dirección del formulario que abre el código. */
    @Column(length = 500)
    private String enlace;

    @Column(length = 120)
    private String titulo = "Su opinión nos ayuda a mejorar";

    @Column(length = 300)
    private String texto = "Escanee el código con la cámara de su celular y responda la encuesta de satisfacción de servicios.";

    /** Diseño propio, como data URL; sin él se usa el del sistema. */
    @Column(columnDefinition = "TEXT")
    private String imagen;

    /** false: la imagen ya trae su código QR y se entrega tal cual. */
    @Column(name = "poner_qr", nullable = false)
    private Boolean ponerQr = true;

    // Centro y lado del código sobre el diseño propio, en porcentaje (el lado, del ancho de la imagen)
    @Column(name = "qr_x", nullable = false)
    private Double qrX = 50.0;

    @Column(name = "qr_y", nullable = false)
    private Double qrY = 60.0;

    @Column(name = "qr_lado", nullable = false)
    private Double qrLado = 40.0;

    @Column(name = "actualizado_por", length = 150)
    private String actualizadoPor;

    @Column(name = "actualizado_el")
    private LocalDateTime actualizadoEl;

    public Long getId() { return id; }
    public String getEnlace() { return enlace; }
    public void setEnlace(String enlace) { this.enlace = enlace; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public String getTexto() { return texto; }
    public void setTexto(String texto) { this.texto = texto; }
    public String getImagen() { return imagen; }
    public void setImagen(String imagen) { this.imagen = imagen; }
    public Boolean getPonerQr() { return ponerQr; }
    public void setPonerQr(Boolean ponerQr) { this.ponerQr = ponerQr; }
    public Double getQrX() { return qrX; }
    public void setQrX(Double qrX) { this.qrX = qrX; }
    public Double getQrY() { return qrY; }
    public void setQrY(Double qrY) { this.qrY = qrY; }
    public Double getQrLado() { return qrLado; }
    public void setQrLado(Double qrLado) { this.qrLado = qrLado; }
    public String getActualizadoPor() { return actualizadoPor; }
    public void setActualizadoPor(String actualizadoPor) { this.actualizadoPor = actualizadoPor; }
    public LocalDateTime getActualizadoEl() { return actualizadoEl; }
    public void setActualizadoEl(LocalDateTime actualizadoEl) { this.actualizadoEl = actualizadoEl; }
}
