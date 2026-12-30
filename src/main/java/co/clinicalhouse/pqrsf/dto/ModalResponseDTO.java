package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.ModalFormulario;

import java.time.LocalDateTime;

/** Modal tal como lo ve el panel (sin la imagen: se pide aparte para no cargar los listados). */
public record ModalResponseDTO(
        Long id,
        String titulo,
        String formulario,
        String sede,
        Integer anchoPorcentaje,
        Boolean activo,
        String nombreArchivo,
        String tipoMime,
        Long tamanoBytes,
        String creadoPor,
        LocalDateTime fechaCreacion,
        String actualizadoPor,
        LocalDateTime fechaActualizacion
) {
    public static ModalResponseDTO de(ModalFormulario m) {
        return new ModalResponseDTO(m.getId(), m.getTitulo(), m.getFormulario(), m.getSede(), m.getAnchoPorcentaje(), m.getActivo(),
                m.getNombreArchivo(), m.getTipoMime(), m.getTamanoBytes(), m.getCreadoPor(), m.getFechaCreacion(),
                m.getActualizadoPor(), m.getFechaActualizacion());
    }
}
