package co.clinicalhouse.pqrsf.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Cómo se resolvió una PQRSF o un reintegro (pestaña «Solución» del detalle).
 * {@code fecha} y {@code solucionadaPor} son null mientras siga abierta; {@code limite}, en los reintegros, que no tienen plazo.
 */
public record SolucionDTO(String radicado, String consecutivoRespuesta, LocalDateTime desde, LocalDateTime limite,
                          LocalDateTime fecha, String solucionadaPor, List<Respuesta> respuestas) {

    /** Lo que se le respondió a la persona, o el cierre sin correo (entonces solo trae {@code nota}). {@code cierre}: con esta se solucionó. */
    public record Respuesta(Long id, LocalDateTime fecha, String funcionario, String correoDestino, String asunto, String mensaje,
                            String nota, boolean cierre, List<Archivo> archivos) {}

    public record Archivo(Long id, String nombreOriginal, String nombreAlmacenado, String tipoMime, Long tamanoBytes) {}
}
