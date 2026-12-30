package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.Salida;

import java.time.LocalDateTime;
import java.util.List;

/** Una salida con consecutivo CH. {@code mensaje} y {@code adjuntos} solo van al abrirla. */
public record SalidaDTO(Long id, String consecutivo, String tipo, String radicado, String sede, String entidad, String dirigidoA,
                        String correoDestino, String copia, String asunto, String mensaje, LocalDateTime fecha, String usuarioNombre,
                        Boolean enviado, int totalAdjuntos, List<Archivo> adjuntos) {

    public record Archivo(Long id, String nombreOriginal, String nombreAlmacenado, String tipoMime, Long tamanoBytes) {}

    public static SalidaDTO de(Salida s, boolean completa, boolean conAdjuntos) {
        return new SalidaDTO(s.getId(), s.getConsecutivo(), s.getTipo(), s.getRadicado(), s.getSede(), s.getEntidad(), s.getDirigidoA(),
                s.getCorreoDestino(), s.getCopia(), s.getAsunto(), completa ? s.getMensaje() : null, s.getFecha(), s.getUsuarioNombre(),
                s.getEnviado(), s.getAdjuntos().size(),
                !conAdjuntos ? List.of() : s.getAdjuntos().stream()
                        .map(a -> new Archivo(a.getId(), a.getNombreOriginal(), a.getNombreAlmacenado(), a.getTipoMime(), a.getTamanoBytes())).toList());
    }
}
