package co.clinicalhouse.pqrsf.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/** Campos del formulario público de solicitud de reintegro (multipart/form-data). */
public class ReintegroRequestDTO {

    @NotNull(message = "La fecha de recepción es obligatoria.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fechaRecepcion;

    // 1. Datos de quien realizó el pago
    @NotBlank(message = "El nombre de quien realizó el pago es obligatorio.")
    @Size(max = 200, message = "El nombre de quien realizó el pago es demasiado largo.")
    private String pagadorNombre;

    @Size(max = 200, message = "El nombre del representante legal es demasiado largo.")
    private String pagadorRepresentanteLegal;

    @NotBlank(message = "El tipo de documento de quien realizó el pago es obligatorio.")
    private String pagadorTipoDocumento;

    @NotBlank(message = "El número de documento de quien realizó el pago es obligatorio.")
    @Pattern(regexp = "^[0-9A-Za-z-]{3,20}$", message = "El número de documento de quien realizó el pago no es válido.")
    private String pagadorNumeroDocumento;

    @NotBlank(message = "El correo electrónico es obligatorio.")
    @Email(message = "El correo electrónico no es válido.")
    @Size(max = 150, message = "El correo electrónico es demasiado largo.")
    private String pagadorCorreo;

    @Pattern(regexp = "^[0-9+ ]{0,20}$", message = "El teléfono de contacto solo puede contener números.")
    private String pagadorTelefono;

    // 2. Información de la transacción
    @Size(max = 200, message = "El servicio adquirido es demasiado largo.")
    private String servicioAdquirido;

    @Size(max = 60, message = "El número de factura es demasiado largo.")
    private String numeroFactura;

    @NotBlank(message = "El motivo del reintegro es obligatorio.")
    @Size(max = 5000, message = "El motivo del reintegro es demasiado largo (máximo 5000 caracteres).")
    private String motivo;

    // 3. Pago a terceros (opcional)
    @Size(max = 200, message = "El nombre del tercero es demasiado largo.")
    private String terceroNombre;

    @Size(max = 200, message = "El nombre del representante legal del tercero es demasiado largo.")
    private String terceroRepresentanteLegal;

    private String terceroTipoDocumento;

    @Pattern(regexp = "^[0-9A-Za-z-]{0,20}$", message = "El número de identificación del tercero no es válido.")
    private String terceroNumeroDocumento;

    // 4. Forma de pago
    @NotBlank(message = "El nombre del titular de la cuenta es obligatorio.")
    @Size(max = 200, message = "El nombre del titular es demasiado largo.")
    private String titularNombre;

    @NotBlank(message = "El tipo de identificación del titular es obligatorio.")
    private String titularTipoDocumento;

    @NotBlank(message = "El número de identificación del titular es obligatorio.")
    @Pattern(regexp = "^[0-9A-Za-z-]{3,20}$", message = "El número de identificación del titular no es válido.")
    private String titularNumeroDocumento;

    @NotBlank(message = "La entidad bancaria es obligatoria.")
    @Size(max = 120, message = "El nombre de la entidad bancaria es demasiado largo.")
    private String banco;

    @NotBlank(message = "El tipo de cuenta es obligatorio.")
    @Pattern(regexp = "^(Ahorros|Corriente)$", message = "El tipo de cuenta debe ser Ahorros o Corriente.")
    private String tipoCuenta;

    @NotBlank(message = "El número de cuenta es obligatorio.")
    @Pattern(regexp = "^[0-9]{4,30}$", message = "El número de cuenta solo puede contener números.")
    private String numeroCuenta;

    // Aceptaciones y verificación
    private Boolean aceptaTerminos;
    private Boolean aceptaTratamientoDatos;
    /** Casilla «No soy un robot» del formulario (obligatoria). */
    private Boolean noSoyRobot;

    public LocalDate getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDate fechaRecepcion) { this.fechaRecepcion = fechaRecepcion; }
    public String getPagadorNombre() { return pagadorNombre; }
    public void setPagadorNombre(String v) { this.pagadorNombre = v; }
    public String getPagadorRepresentanteLegal() { return pagadorRepresentanteLegal; }
    public void setPagadorRepresentanteLegal(String v) { this.pagadorRepresentanteLegal = v; }
    public String getPagadorTipoDocumento() { return pagadorTipoDocumento; }
    public void setPagadorTipoDocumento(String v) { this.pagadorTipoDocumento = v; }
    public String getPagadorNumeroDocumento() { return pagadorNumeroDocumento; }
    public void setPagadorNumeroDocumento(String v) { this.pagadorNumeroDocumento = v; }
    public String getPagadorCorreo() { return pagadorCorreo; }
    public void setPagadorCorreo(String v) { this.pagadorCorreo = v; }
    public String getPagadorTelefono() { return pagadorTelefono; }
    public void setPagadorTelefono(String v) { this.pagadorTelefono = v; }
    public String getServicioAdquirido() { return servicioAdquirido; }
    public void setServicioAdquirido(String v) { this.servicioAdquirido = v; }
    public String getNumeroFactura() { return numeroFactura; }
    public void setNumeroFactura(String v) { this.numeroFactura = v; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String v) { this.motivo = v; }
    public String getTerceroNombre() { return terceroNombre; }
    public void setTerceroNombre(String v) { this.terceroNombre = v; }
    public String getTerceroRepresentanteLegal() { return terceroRepresentanteLegal; }
    public void setTerceroRepresentanteLegal(String v) { this.terceroRepresentanteLegal = v; }
    public String getTerceroTipoDocumento() { return terceroTipoDocumento; }
    public void setTerceroTipoDocumento(String v) { this.terceroTipoDocumento = v; }
    public String getTerceroNumeroDocumento() { return terceroNumeroDocumento; }
    public void setTerceroNumeroDocumento(String v) { this.terceroNumeroDocumento = v; }
    public String getTitularNombre() { return titularNombre; }
    public void setTitularNombre(String v) { this.titularNombre = v; }
    public String getTitularTipoDocumento() { return titularTipoDocumento; }
    public void setTitularTipoDocumento(String v) { this.titularTipoDocumento = v; }
    public String getTitularNumeroDocumento() { return titularNumeroDocumento; }
    public void setTitularNumeroDocumento(String v) { this.titularNumeroDocumento = v; }
    public String getBanco() { return banco; }
    public void setBanco(String v) { this.banco = v; }
    public String getTipoCuenta() { return tipoCuenta; }
    public void setTipoCuenta(String v) { this.tipoCuenta = v; }
    public String getNumeroCuenta() { return numeroCuenta; }
    public void setNumeroCuenta(String v) { this.numeroCuenta = v; }
    public Boolean getAceptaTerminos() { return aceptaTerminos; }
    public void setAceptaTerminos(Boolean v) { this.aceptaTerminos = v; }
    public Boolean getAceptaTratamientoDatos() { return aceptaTratamientoDatos; }
    public void setAceptaTratamientoDatos(Boolean v) { this.aceptaTratamientoDatos = v; }
    public Boolean getNoSoyRobot() { return noSoyRobot; }
    public void setNoSoyRobot(Boolean v) { this.noSoyRobot = v; }
}
