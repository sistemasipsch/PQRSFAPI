package co.clinicalhouse.pqrsf.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/**
 * Datos de una tutela o requerimiento que escribe una persona o que leyó el sistema.
 * {@code fechaLimite} solo se envía cuando el documento da el día y la hora; si va vacía, se calcula con el término.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TutelaDatosDTO(Long tipoId, String radicadoExterno, String entidad, String correoEntidad, String accionante, String accionanteDocumento,
                             String afectado, String afectadoDocumento, String accionado, String asunto, String descripcion, String observaciones,
                             LocalDateTime fechaRecepcion, Integer plazo, String unidad, LocalDateTime fechaLimite, String sede, String responsable) {}
