package co.clinicalhouse.pqrsf.dto;

import java.time.LocalDateTime;

/**
 * Notificación de la campanilla del panel.
 *
 * @param tipo  NUEVA_PQRSF | ASIGNADA | POR_VENCER | VENCIDA | NUEVO_REINTEGRO | NUEVA_ENCUESTA
 *              | NUEVA_TUTELA | TUTELA_EN_ESPERA | TUTELA_ASIGNADA | TUTELA_POR_VENCER | TUTELA_VENCIDA
 * @param id    id de la solicitud o encuesta
 * @param nueva true si llegó después de la última vez que el usuario abrió la campanilla
 */
public record NotificacionDTO(String tipo, Long id, String titulo, String detalle, LocalDateTime fecha, boolean nueva) {}
