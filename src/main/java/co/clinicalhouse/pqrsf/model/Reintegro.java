package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Solicitud de reintegro de dinero radicada desde el formulario público (/reintegros).
 * Es independiente de las PQRSF: tiene su propio consecutivo (CH-REI-AAAA-00001), adjuntos y trazabilidad.
 */
@Entity
@Table(name = "reintegros")
public class Reintegro {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 40)
    private String consecutivo;

    @Column(name = "fecha_recepcion", nullable = false)
    private LocalDate fechaRecepcion;

    @Column(name = "fecha_radicacion", nullable = false, updatable = false)
    private LocalDateTime fechaRadicacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    // 1. Datos de quien realizó el pago
    @Column(name = "pagador_nombre", nullable = false, length = 200)
    private String pagadorNombre;

    @Column(name = "pagador_representante_legal", length = 200)
    private String pagadorRepresentanteLegal;

    @Column(name = "pagador_tipo_documento", nullable = false, length = 60)
    private String pagadorTipoDocumento;

    @Column(name = "pagador_numero_documento", nullable = false, length = 30)
    private String pagadorNumeroDocumento;

    @Column(name = "pagador_correo", nullable = false, length = 150)
    private String pagadorCorreo;

    @Column(name = "pagador_telefono", length = 40)
    private String pagadorTelefono;

    // 2. Información de la transacción
    @Column(name = "servicio_adquirido", length = 200)
    private String servicioAdquirido;

    @Column(name = "numero_factura", length = 60)
    private String numeroFactura;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String motivo;

    // 3. Autorización de pago a terceros (opcional)
    @Column(name = "tercero_nombre", length = 200)
    private String terceroNombre;

    @Column(name = "tercero_representante_legal", length = 200)
    private String terceroRepresentanteLegal;

    @Column(name = "tercero_tipo_documento", length = 60)
    private String terceroTipoDocumento;

    @Column(name = "tercero_numero_documento", length = 30)
    private String terceroNumeroDocumento;

    // 4. Forma de pago (transferencia)
    @Column(name = "titular_nombre", nullable = false, length = 200)
    private String titularNombre;

    @Column(name = "titular_tipo_documento", nullable = false, length = 60)
    private String titularTipoDocumento;

    @Column(name = "titular_numero_documento", nullable = false, length = 30)
    private String titularNumeroDocumento;

    @Column(nullable = false, length = 120)
    private String banco;

    @Column(name = "tipo_cuenta", nullable = false, length = 20)
    private String tipoCuenta; // Ahorros | Corriente

    @Column(name = "numero_cuenta", nullable = false, length = 40)
    private String numeroCuenta;

    // Aceptaciones
    @Column(name = "acepta_terminos", nullable = false)
    private Boolean aceptaTerminos = false;

    @Column(name = "acepta_tratamiento_datos", nullable = false)
    private Boolean aceptaTratamientoDatos = false;

    @Column(name = "ip_origen", length = 60)
    private String ipOrigen;

    // Gestión
    @Column(nullable = false, length = 30)
    private String estado = "radicado";

    @Column(name = "responsable_asignado", length = 150)
    private String responsableAsignado = "Sin asignar";

    @OneToMany(mappedBy = "reintegro", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("id ASC")
    private List<ReintegroAdjunto> adjuntos = new ArrayList<>();

    @OneToMany(mappedBy = "reintegro", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("fechaRegistro DESC")
    private List<ReintegroTraza> trazas = new ArrayList<>();

    public void addAdjunto(ReintegroAdjunto a) {
        adjuntos.add(a);
        a.setReintegro(this);
    }

    public void addTraza(ReintegroTraza t) {
        trazas.add(t);
        t.setReintegro(this);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getConsecutivo() { return consecutivo; }
    public void setConsecutivo(String consecutivo) { this.consecutivo = consecutivo; }
    public LocalDate getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDate fechaRecepcion) { this.fechaRecepcion = fechaRecepcion; }
    public LocalDateTime getFechaRadicacion() { return fechaRadicacion; }
    public void setFechaRadicacion(LocalDateTime fechaRadicacion) { this.fechaRadicacion = fechaRadicacion; }
    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }
    public String getPagadorNombre() { return pagadorNombre; }
    public void setPagadorNombre(String pagadorNombre) { this.pagadorNombre = pagadorNombre; }
    public String getPagadorRepresentanteLegal() { return pagadorRepresentanteLegal; }
    public void setPagadorRepresentanteLegal(String v) { this.pagadorRepresentanteLegal = v; }
    public String getPagadorTipoDocumento() { return pagadorTipoDocumento; }
    public void setPagadorTipoDocumento(String v) { this.pagadorTipoDocumento = v; }
    public String getPagadorNumeroDocumento() { return pagadorNumeroDocumento; }
    public void setPagadorNumeroDocumento(String v) { this.pagadorNumeroDocumento = v; }
    public String getPagadorCorreo() { return pagadorCorreo; }
    public void setPagadorCorreo(String pagadorCorreo) { this.pagadorCorreo = pagadorCorreo; }
    public String getPagadorTelefono() { return pagadorTelefono; }
    public void setPagadorTelefono(String pagadorTelefono) { this.pagadorTelefono = pagadorTelefono; }
    public String getServicioAdquirido() { return servicioAdquirido; }
    public void setServicioAdquirido(String servicioAdquirido) { this.servicioAdquirido = servicioAdquirido; }
    public String getNumeroFactura() { return numeroFactura; }
    public void setNumeroFactura(String numeroFactura) { this.numeroFactura = numeroFactura; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public String getTerceroNombre() { return terceroNombre; }
    public void setTerceroNombre(String terceroNombre) { this.terceroNombre = terceroNombre; }
    public String getTerceroRepresentanteLegal() { return terceroRepresentanteLegal; }
    public void setTerceroRepresentanteLegal(String v) { this.terceroRepresentanteLegal = v; }
    public String getTerceroTipoDocumento() { return terceroTipoDocumento; }
    public void setTerceroTipoDocumento(String v) { this.terceroTipoDocumento = v; }
    public String getTerceroNumeroDocumento() { return terceroNumeroDocumento; }
    public void setTerceroNumeroDocumento(String v) { this.terceroNumeroDocumento = v; }
    public String getTitularNombre() { return titularNombre; }
    public void setTitularNombre(String titularNombre) { this.titularNombre = titularNombre; }
    public String getTitularTipoDocumento() { return titularTipoDocumento; }
    public void setTitularTipoDocumento(String v) { this.titularTipoDocumento = v; }
    public String getTitularNumeroDocumento() { return titularNumeroDocumento; }
    public void setTitularNumeroDocumento(String v) { this.titularNumeroDocumento = v; }
    public String getBanco() { return banco; }
    public void setBanco(String banco) { this.banco = banco; }
    public String getTipoCuenta() { return tipoCuenta; }
    public void setTipoCuenta(String tipoCuenta) { this.tipoCuenta = tipoCuenta; }
    public String getNumeroCuenta() { return numeroCuenta; }
    public void setNumeroCuenta(String numeroCuenta) { this.numeroCuenta = numeroCuenta; }
    public Boolean getAceptaTerminos() { return aceptaTerminos; }
    public void setAceptaTerminos(Boolean aceptaTerminos) { this.aceptaTerminos = aceptaTerminos; }
    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public String getIpOrigen() { return ipOrigen; }
    public void setIpOrigen(String ipOrigen) { this.ipOrigen = ipOrigen; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public String getResponsableAsignado() { return responsableAsignado; }
    public void setResponsableAsignado(String responsableAsignado) { this.responsableAsignado = responsableAsignado; }
    public List<ReintegroAdjunto> getAdjuntos() { return adjuntos; }
    public List<ReintegroTraza> getTrazas() { return trazas; }
}
