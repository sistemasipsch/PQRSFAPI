package co.clinicalhouse.pqrsf.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Tutela, desacato o requerimiento de un ente de control. Todo vive en esta tabla: primero en la sala de espera
 * ({@link #EN_ESPERA}, sin consecutivo) y, al radicarse, con los mismos estados de una PQRSF.
 */
@Entity
@Table(name = "tutelas", indexes = {
        @Index(name = "idx_tutelas_estado", columnList = "estado"),
        @Index(name = "idx_tutelas_radicado_externo", columnList = "radicado_externo")})
public class Tutela {

    public static final String EN_ESPERA = "en espera";
    public static final String CANCELADA = "cancelada";
    public static final String RADICADO = "radicado";
    public static final String SOLUCIONADO = "solucionado";
    /** Estados de lo que ya tiene número. */
    public static final List<String> ESTADOS = List.of(RADICADO, "revisado", "en proceso", SOLUCIONADO);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 20)
    private String estado = EN_ESPERA;

    /** null: el sistema no supo de qué tipo es (solo en la sala de espera). */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "tipo_id")
    private TipoTutela tipo;

    /** Radicado TUT-CH-00001-27; null mientras está en la sala de espera o si se canceló allí. */
    @Column(unique = true, length = 255)
    private String consecutivo;

    /** Consecutivo CH de la respuesta que la solucionó. */
    @Column(name = "consecutivo_respuesta", length = 255)
    private String consecutivoRespuesta;

    /** Número del proceso judicial (23 dígitos) o del oficio del ente de control. */
    @Column(name = "radicado_externo", length = 60)
    private String radicadoExterno;

    /** Juzgado o ente de control que la envía. */
    @Column(length = 200)
    private String entidad;

    /** A dónde se responde. */
    @Column(name = "correo_entidad", length = 150)
    private String correoEntidad;

    @Column(length = 200)
    private String accionante;

    @Column(name = "accionante_documento", length = 40)
    private String accionanteDocumento;

    /** Paciente, cuando la tutela la presenta otra persona en su nombre. */
    @Column(length = 200)
    private String afectado;

    @Column(name = "afectado_documento", length = 40)
    private String afectadoDocumento;

    @Column(length = 300)
    private String accionado;

    @Column(length = 300)
    private String asunto;

    @Column(columnDefinition = "TEXT")
    private String descripcion;

    @Column(columnDefinition = "TEXT")
    private String observaciones;

    /** Cuándo se notificó: desde aquí corre el término, también en la sala de espera. */
    @Column(name = "fecha_recepcion", nullable = false)
    private LocalDateTime fechaRecepcion;

    /** Término con el que se calculó la fecha límite. */
    private Integer plazo;

    /** HORAS | DIAS_HABILES (ver TipoTutela). */
    @Column(length = 20)
    private String unidad;

    @Column(name = "fecha_limite", nullable = false)
    private LocalDateTime fechaLimite;

    /** true si la fecha límite se escribió (el auto da día y hora) y no sale del término. */
    @Column(name = "limite_exacto")
    private Boolean limiteExacto;

    @Column(name = "fecha_radicacion")
    private LocalDateTime fechaRadicacion;

    @Column(name = "fecha_actualizacion")
    private LocalDateTime fechaActualizacion;

    @Column(name = "responsable_asignado", nullable = false, length = 150)
    private String responsableAsignado = "Sin asignar";

    @Column(name = "asignada_el")
    private LocalDateTime asignadaEl;

    @Column(name = "asignada_por", length = 150)
    private String asignadaPor;

    @Column(length = 120)
    private String sede;

    /** CORREO | MANUAL. */
    @Column(nullable = false, length = 20)
    private String origen;

    @Column(name = "radicado_por", length = 150)
    private String radicadoPor;

    @Column(name = "radicado_por_nombre", length = 200)
    private String radicadoPorNombre;

    /** Identificador del correo, para no recibirlo dos veces; null si se radicó sin correo. */
    @Column(name = "mensaje_id", unique = true, length = 300)
    private String mensajeId;

    @Column(length = 150)
    private String remitente;

    @Column(name = "nombre_remitente", length = 150)
    private String nombreRemitente;

    /** El correo tal como llegó. */
    @Column(columnDefinition = "TEXT")
    private String mensaje;

    /** Por qué el sistema la clasificó así. */
    @Column(length = 500)
    private String motivo;

    /** Lo que una persona debe confirmar, una nota por renglón. */
    @Column(columnDefinition = "TEXT")
    private String notas;

    @Column(name = "motivo_cancelacion", length = 500)
    private String motivoCancelacion;

    /** Último aviso de vencimiento enviado: 1 por vencer, 2 urgente, 3 vencida. */
    @Column(name = "aviso_enviado")
    private Integer avisoEnviado;

    @OneToMany(mappedBy = "tutela", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<TutelaAdjunto> adjuntos = new ArrayList<>();

    @OneToMany(mappedBy = "tutela", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<TutelaTraza> trazas = new ArrayList<>();

    public void addAdjunto(TutelaAdjunto a) {
        adjuntos.add(a);
        a.setTutela(this);
    }

    public void addTraza(TutelaTraza t) {
        trazas.add(t);
        t.setTutela(this);
    }

    /** ¿Ya tiene número? */
    public boolean radicada() { return ESTADOS.contains(estado); }

    public boolean esDeEnteControl() { return tipo != null && TipoTutela.ENTE_CONTROL.equals(tipo.getClase()); }

    /** Lo que hace falta para radicarla. */
    public List<String> faltantes() {
        List<String> faltan = new ArrayList<>();
        if (tipo == null) faltan.add("Tipo");
        if (vacio(entidad)) faltan.add(esDeEnteControl() ? "Ente de control" : "Juzgado");
        if (vacio(radicadoExterno)) faltan.add(esDeEnteControl() ? "Número del oficio" : "Número del proceso");
        if (!esDeEnteControl() && vacio(accionante)) faltan.add("Accionante");
        return faltan;
    }

    private static boolean vacio(String s) { return s == null || s.isBlank(); }

    public Long getId() { return id; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public TipoTutela getTipo() { return tipo; }
    public void setTipo(TipoTutela tipo) { this.tipo = tipo; }
    public List<TutelaAdjunto> getAdjuntos() { return adjuntos; }
    public List<TutelaTraza> getTrazas() { return trazas; }
    public String getConsecutivo() { return consecutivo; }
    public void setConsecutivo(String consecutivo) { this.consecutivo = consecutivo; }
    public String getConsecutivoRespuesta() { return consecutivoRespuesta; }
    public void setConsecutivoRespuesta(String consecutivoRespuesta) { this.consecutivoRespuesta = consecutivoRespuesta; }
    public String getRadicadoExterno() { return radicadoExterno; }
    public void setRadicadoExterno(String radicadoExterno) { this.radicadoExterno = radicadoExterno; }
    public String getEntidad() { return entidad; }
    public void setEntidad(String entidad) { this.entidad = entidad; }
    public String getCorreoEntidad() { return correoEntidad; }
    public void setCorreoEntidad(String correoEntidad) { this.correoEntidad = correoEntidad; }
    public String getAccionante() { return accionante; }
    public void setAccionante(String accionante) { this.accionante = accionante; }
    public String getAccionanteDocumento() { return accionanteDocumento; }
    public void setAccionanteDocumento(String accionanteDocumento) { this.accionanteDocumento = accionanteDocumento; }
    public String getAfectado() { return afectado; }
    public void setAfectado(String afectado) { this.afectado = afectado; }
    public String getAfectadoDocumento() { return afectadoDocumento; }
    public void setAfectadoDocumento(String afectadoDocumento) { this.afectadoDocumento = afectadoDocumento; }
    public String getAccionado() { return accionado; }
    public void setAccionado(String accionado) { this.accionado = accionado; }
    public String getAsunto() { return asunto; }
    public void setAsunto(String asunto) { this.asunto = asunto; }
    public String getDescripcion() { return descripcion; }
    public void setDescripcion(String descripcion) { this.descripcion = descripcion; }
    public String getObservaciones() { return observaciones; }
    public void setObservaciones(String observaciones) { this.observaciones = observaciones; }
    public LocalDateTime getFechaRecepcion() { return fechaRecepcion; }
    public void setFechaRecepcion(LocalDateTime fechaRecepcion) { this.fechaRecepcion = fechaRecepcion; }
    public Integer getPlazo() { return plazo; }
    public void setPlazo(Integer plazo) { this.plazo = plazo; }
    public String getUnidad() { return unidad; }
    public void setUnidad(String unidad) { this.unidad = unidad; }
    public LocalDateTime getFechaLimite() { return fechaLimite; }
    public void setFechaLimite(LocalDateTime fechaLimite) { this.fechaLimite = fechaLimite; }
    public Boolean getLimiteExacto() { return limiteExacto; }
    public void setLimiteExacto(Boolean limiteExacto) { this.limiteExacto = limiteExacto; }
    public LocalDateTime getFechaRadicacion() { return fechaRadicacion; }
    public void setFechaRadicacion(LocalDateTime fechaRadicacion) { this.fechaRadicacion = fechaRadicacion; }
    public LocalDateTime getFechaActualizacion() { return fechaActualizacion; }
    public void setFechaActualizacion(LocalDateTime fechaActualizacion) { this.fechaActualizacion = fechaActualizacion; }
    public String getResponsableAsignado() { return responsableAsignado; }
    public void setResponsableAsignado(String responsableAsignado) { this.responsableAsignado = responsableAsignado; }
    public LocalDateTime getAsignadaEl() { return asignadaEl; }
    public void setAsignadaEl(LocalDateTime asignadaEl) { this.asignadaEl = asignadaEl; }
    public String getAsignadaPor() { return asignadaPor; }
    public void setAsignadaPor(String asignadaPor) { this.asignadaPor = asignadaPor; }
    public String getSede() { return sede; }
    public void setSede(String sede) { this.sede = sede; }
    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }
    public String getRadicadoPor() { return radicadoPor; }
    public void setRadicadoPor(String radicadoPor) { this.radicadoPor = radicadoPor; }
    public String getRadicadoPorNombre() { return radicadoPorNombre; }
    public void setRadicadoPorNombre(String radicadoPorNombre) { this.radicadoPorNombre = radicadoPorNombre; }
    public String getMensajeId() { return mensajeId; }
    public void setMensajeId(String mensajeId) { this.mensajeId = mensajeId; }
    public String getRemitente() { return remitente; }
    public void setRemitente(String remitente) { this.remitente = remitente; }
    public String getNombreRemitente() { return nombreRemitente; }
    public void setNombreRemitente(String nombreRemitente) { this.nombreRemitente = nombreRemitente; }
    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public String getNotas() { return notas; }
    public void setNotas(String notas) { this.notas = notas; }
    public String getMotivoCancelacion() { return motivoCancelacion; }
    public void setMotivoCancelacion(String motivoCancelacion) { this.motivoCancelacion = motivoCancelacion; }
    public Integer getAvisoEnviado() { return avisoEnviado; }
    public void setAvisoEnviado(Integer avisoEnviado) { this.avisoEnviado = avisoEnviado; }
}
