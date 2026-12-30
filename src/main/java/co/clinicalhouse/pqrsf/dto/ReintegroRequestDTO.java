package co.clinicalhouse.pqrsf.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * Campos del formulario público de solicitud de reintegro (multipart/form-data).
 * Cada persona (quien pagó, tercero y titular) es NATURAL (nombre por partes) o JURIDICA (razón social y,
 * para quien pagó y el tercero, representante legal por partes). Los nombres se validan en el servicio.
 */
public class ReintegroRequestDTO {

    @NotNull(message = "La fecha de recepción es obligatoria.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fechaRecepcion;

    // 1. Datos de quien realizó el pago
    @NotBlank(message = "Indique si quien realizó el pago es persona natural o jurídica.")
    private String pagadorTipoPersona;
    private String pagadorPrimerApellido;
    private String pagadorSegundoApellido;
    private String pagadorPrimerNombre;
    private String pagadorSegundoNombre;
    @Size(max = 200, message = "La razón social de quien realizó el pago es demasiado larga.")
    private String pagadorRazonSocial;
    private String pagadorRepPrimerApellido;
    private String pagadorRepSegundoApellido;
    private String pagadorRepPrimerNombre;
    private String pagadorRepSegundoNombre;

    @NotBlank(message = "El tipo de documento de quien realizó el pago es obligatorio.")
    private String pagadorTipoDocumento;

    @NotBlank(message = "El número de documento de quien realizó el pago es obligatorio.")
    @Pattern(regexp = "^[0-9]{3,15}$", message = "El número de documento de quien realizó el pago solo puede contener números, sin puntos, guiones, letras ni espacios (entre 3 y 15 dígitos).")
    private String pagadorNumeroDocumento;

    @NotBlank(message = "El correo electrónico es obligatorio.")
    @Email(message = "El correo electrónico no es válido.")
    @Size(max = 150, message = "El correo electrónico es demasiado largo.")
    private String pagadorCorreo;

    @Pattern(regexp = "^((\\+57 )?(3[0-9]{9}|60[0-9]{8})|\\+(?!57 )[0-9]{1,4} [0-9]{7,15})?$", message = "Teléfono de contacto no válido. En Colombia debe tener 10 números y empezar por 3 (celular) o 60 (fijo); solo números, sin puntos, guiones, letras ni espacios.")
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
    private String terceroTipoPersona;
    private String terceroPrimerApellido;
    private String terceroSegundoApellido;
    private String terceroPrimerNombre;
    private String terceroSegundoNombre;
    @Size(max = 200, message = "La razón social del tercero es demasiado larga.")
    private String terceroRazonSocial;
    private String terceroRepPrimerApellido;
    private String terceroRepSegundoApellido;
    private String terceroRepPrimerNombre;
    private String terceroRepSegundoNombre;

    private String terceroTipoDocumento;

    @Pattern(regexp = "^[0-9]{0,15}$", message = "El número de identificación del tercero solo puede contener números, sin puntos, guiones, letras ni espacios.")
    private String terceroNumeroDocumento;

    // 4. Forma de pago
    @NotBlank(message = "Indique si el titular de la cuenta es persona natural o jurídica.")
    private String titularTipoPersona;
    private String titularPrimerApellido;
    private String titularSegundoApellido;
    private String titularPrimerNombre;
    private String titularSegundoNombre;
    @Size(max = 200, message = "La razón social del titular es demasiado larga.")
    private String titularRazonSocial;

    @NotBlank(message = "El tipo de identificación del titular es obligatorio.")
    private String titularTipoDocumento;

    @NotBlank(message = "El número de identificación del titular es obligatorio.")
    @Pattern(regexp = "^[0-9]{3,15}$", message = "El número de identificación del titular solo puede contener números, sin puntos, guiones, letras ni espacios (entre 3 y 15 dígitos).")
    private String titularNumeroDocumento;

    @NotBlank(message = "La entidad bancaria es obligatoria.")
    @Size(max = 120, message = "El nombre de la entidad bancaria es demasiado largo.")
    private String banco;

    @NotBlank(message = "El tipo de cuenta es obligatorio.")
    @Pattern(regexp = "^(Ahorros|Corriente)$", message = "El tipo de cuenta debe ser Ahorros o Corriente.")
    private String tipoCuenta;

    @NotBlank(message = "El número de cuenta es obligatorio.")
    @Pattern(regexp = "^[0-9]{4,30}$", message = "El número de cuenta solo puede contener números, sin puntos, guiones, letras ni espacios.")
    private String numeroCuenta;

    // Aceptaciones y verificación
    private Boolean aceptaTerminos;
    private Boolean aceptaTratamientoDatos;
    /** Casilla «No soy un robot» del formulario (obligatoria). */
    private Boolean noSoyRobot;

    public LocalDate getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDate v) { this.fechaRecepcion = v; }

    public String getPagadorTipoPersona() { return pagadorTipoPersona; }
    public void setPagadorTipoPersona(String v) { this.pagadorTipoPersona = v; }
    public String getPagadorPrimerApellido() { return pagadorPrimerApellido; }
    public void setPagadorPrimerApellido(String v) { this.pagadorPrimerApellido = v; }
    public String getPagadorSegundoApellido() { return pagadorSegundoApellido; }
    public void setPagadorSegundoApellido(String v) { this.pagadorSegundoApellido = v; }
    public String getPagadorPrimerNombre() { return pagadorPrimerNombre; }
    public void setPagadorPrimerNombre(String v) { this.pagadorPrimerNombre = v; }
    public String getPagadorSegundoNombre() { return pagadorSegundoNombre; }
    public void setPagadorSegundoNombre(String v) { this.pagadorSegundoNombre = v; }
    public String getPagadorRazonSocial() { return pagadorRazonSocial; }
    public void setPagadorRazonSocial(String v) { this.pagadorRazonSocial = v; }
    public String getPagadorRepPrimerApellido() { return pagadorRepPrimerApellido; }
    public void setPagadorRepPrimerApellido(String v) { this.pagadorRepPrimerApellido = v; }
    public String getPagadorRepSegundoApellido() { return pagadorRepSegundoApellido; }
    public void setPagadorRepSegundoApellido(String v) { this.pagadorRepSegundoApellido = v; }
    public String getPagadorRepPrimerNombre() { return pagadorRepPrimerNombre; }
    public void setPagadorRepPrimerNombre(String v) { this.pagadorRepPrimerNombre = v; }
    public String getPagadorRepSegundoNombre() { return pagadorRepSegundoNombre; }
    public void setPagadorRepSegundoNombre(String v) { this.pagadorRepSegundoNombre = v; }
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

    public String getTerceroTipoPersona() { return terceroTipoPersona; }
    public void setTerceroTipoPersona(String v) { this.terceroTipoPersona = v; }
    public String getTerceroPrimerApellido() { return terceroPrimerApellido; }
    public void setTerceroPrimerApellido(String v) { this.terceroPrimerApellido = v; }
    public String getTerceroSegundoApellido() { return terceroSegundoApellido; }
    public void setTerceroSegundoApellido(String v) { this.terceroSegundoApellido = v; }
    public String getTerceroPrimerNombre() { return terceroPrimerNombre; }
    public void setTerceroPrimerNombre(String v) { this.terceroPrimerNombre = v; }
    public String getTerceroSegundoNombre() { return terceroSegundoNombre; }
    public void setTerceroSegundoNombre(String v) { this.terceroSegundoNombre = v; }
    public String getTerceroRazonSocial() { return terceroRazonSocial; }
    public void setTerceroRazonSocial(String v) { this.terceroRazonSocial = v; }
    public String getTerceroRepPrimerApellido() { return terceroRepPrimerApellido; }
    public void setTerceroRepPrimerApellido(String v) { this.terceroRepPrimerApellido = v; }
    public String getTerceroRepSegundoApellido() { return terceroRepSegundoApellido; }
    public void setTerceroRepSegundoApellido(String v) { this.terceroRepSegundoApellido = v; }
    public String getTerceroRepPrimerNombre() { return terceroRepPrimerNombre; }
    public void setTerceroRepPrimerNombre(String v) { this.terceroRepPrimerNombre = v; }
    public String getTerceroRepSegundoNombre() { return terceroRepSegundoNombre; }
    public void setTerceroRepSegundoNombre(String v) { this.terceroRepSegundoNombre = v; }
    public String getTerceroTipoDocumento() { return terceroTipoDocumento; }
    public void setTerceroTipoDocumento(String v) { this.terceroTipoDocumento = v; }
    public String getTerceroNumeroDocumento() { return terceroNumeroDocumento; }
    public void setTerceroNumeroDocumento(String v) { this.terceroNumeroDocumento = v; }

    public String getTitularTipoPersona() { return titularTipoPersona; }
    public void setTitularTipoPersona(String v) { this.titularTipoPersona = v; }
    public String getTitularPrimerApellido() { return titularPrimerApellido; }
    public void setTitularPrimerApellido(String v) { this.titularPrimerApellido = v; }
    public String getTitularSegundoApellido() { return titularSegundoApellido; }
    public void setTitularSegundoApellido(String v) { this.titularSegundoApellido = v; }
    public String getTitularPrimerNombre() { return titularPrimerNombre; }
    public void setTitularPrimerNombre(String v) { this.titularPrimerNombre = v; }
    public String getTitularSegundoNombre() { return titularSegundoNombre; }
    public void setTitularSegundoNombre(String v) { this.titularSegundoNombre = v; }
    public String getTitularRazonSocial() { return titularRazonSocial; }
    public void setTitularRazonSocial(String v) { this.titularRazonSocial = v; }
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

    /** Sede de la IPS (opcional): si no se elige, la solicitud queda «Sin sede» para asignarla desde el panel. */
    @Size(max = 120, message = "La sede no es válida")
    private String sede;

    /** Radicación manual: consecutivo elegido; vacío = el principal. En los formularios públicos se ignora. */
    @Size(max = 20, message = "El consecutivo no es válido")
    private String serie;

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }

    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
}
