package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.TipoTutela;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.model.TutelaAdjunto;
import co.clinicalhouse.pqrsf.model.TutelaTraza;
import co.clinicalhouse.pqrsf.service.TipoTutelaService;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;

import java.time.LocalDateTime;
import java.util.List;

/** Una tutela o requerimiento para el panel. En la lista, los textos largos, los documentos y la trazabilidad van vacíos. */
public record TutelaResponseDTO(
        Long id, String consecutivo, String consecutivoRespuesta, String estado,
        Long tipoId, String tipo, String clase,
        String radicadoExterno, String entidad, String correoEntidad,
        String accionante, String accionanteDocumento, String afectado, String afectadoDocumento, String accionado,
        String asunto, String descripcion, String observaciones,
        LocalDateTime fechaRecepcion, Integer plazo, String unidad, String termino, LocalDateTime fechaLimite, boolean limiteExacto,
        LocalDateTime fechaRadicacion, LocalDateTime fechaActualizacion,
        String responsableAsignado, String sede, String origen, String radicadoPorNombre,
        String remitente, String nombreRemitente, String mensaje, String motivo, List<String> notas, List<String> faltantes, String motivoCancelacion,
        String nivelSemaforo, String urgencia, String tiempoRespuestaTexto,
        int totalAdjuntos, List<Adjunto> adjuntos, List<Traza> trazas, List<Relacionada> relacionadas) {

    public record Adjunto(Long id, String tipoDocumento, String nombreOriginal, String nombreAlmacenado, String tipoMime, Long tamanoBytes) {
        static Adjunto de(TutelaAdjunto a) {
            return new Adjunto(a.getId(), a.getTipoDocumento(), a.getNombreOriginal(), a.getNombreAlmacenado(), a.getTipoMime(), a.getTamanoBytes());
        }
    }

    public record Traza(Long id, String estadoAnterior, String estadoNuevo, String observacion, String usuarioResponsable, LocalDateTime fechaRegistro) {
        static Traza de(TutelaTraza t) {
            return new Traza(t.getId(), t.getEstadoAnterior(), t.getEstadoNuevo(), t.getObservacion(), t.getUsuarioResponsable(), t.getFechaRegistro());
        }
    }

    /** Otra actuación del mismo proceso (el fallo o el desacato de la misma tutela). */
    public record Relacionada(Long id, String consecutivo, String tipo, String estado, LocalDateTime fechaRecepcion) {}

    public static SlaPolicy.Evaluacion semaforo(Tutela t) {
        return SlaPolicy.evaluarHasta(t.getFechaRecepcion(), t.getFechaLimite(), t.getEstado(), LocalDateTime.now());
    }

    public static TutelaResponseDTO de(Tutela t, boolean completo, List<Relacionada> relacionadas) {
        SlaPolicy.Evaluacion sla = semaforo(t);
        TipoTutela tipo = t.getTipo();
        boolean exacto = Boolean.TRUE.equals(t.getLimiteExacto());
        return new TutelaResponseDTO(t.getId(), t.getConsecutivo(), t.getConsecutivoRespuesta(), t.getEstado(),
                tipo == null ? null : tipo.getId(), tipo == null ? null : tipo.getNombre(), tipo == null ? null : tipo.getClase(),
                t.getRadicadoExterno(), t.getEntidad(), t.getCorreoEntidad(), t.getAccionante(), t.getAccionanteDocumento(), t.getAfectado(),
                t.getAfectadoDocumento(), t.getAccionado(), t.getAsunto(), completo ? t.getDescripcion() : null, completo ? t.getObservaciones() : null,
                t.getFechaRecepcion(), t.getPlazo(), t.getUnidad(), exacto ? "Hasta la fecha indicada" : TipoTutelaService.termino(t.getPlazo(), t.getUnidad()),
                t.getFechaLimite(), exacto, t.getFechaRadicacion(), t.getFechaActualizacion(), t.getResponsableAsignado(), t.getSede(), t.getOrigen(),
                t.getRadicadoPorNombre(), t.getRemitente(), t.getNombreRemitente(), completo ? t.getMensaje() : null, t.getMotivo(),
                t.getNotas() == null || t.getNotas().isBlank() ? List.of() : List.of(t.getNotas().split("\n")), t.faltantes(), t.getMotivoCancelacion(),
                sla.semaforo().name(), SlaPolicy.urgencia(sla).name(), sla.texto(), t.getAdjuntos().size(),
                completo ? t.getAdjuntos().stream().map(Adjunto::de).toList() : List.of(),
                completo ? t.getTrazas().stream().map(Traza::de).toList() : List.of(), relacionadas);
    }

    /** Sin lo que el rol no puede ver: el contenido, los documentos y la trazabilidad. */
    public TutelaResponseDTO limitar(boolean detalle, boolean verAdjuntos, boolean verTrazas) {
        return new TutelaResponseDTO(id, consecutivo, consecutivoRespuesta, estado, tipoId, tipo, clase, radicadoExterno, entidad, correoEntidad,
                accionante, accionanteDocumento, afectado, afectadoDocumento, accionado, asunto, detalle ? descripcion : null,
                detalle ? observaciones : null, fechaRecepcion, plazo, unidad, termino, fechaLimite, limiteExacto, fechaRadicacion, fechaActualizacion,
                responsableAsignado, sede, origen, radicadoPorNombre, remitente, nombreRemitente, detalle ? mensaje : null, motivo,
                detalle ? notas : List.of(), faltantes, motivoCancelacion, nivelSemaforo, urgencia, tiempoRespuestaTexto, totalAdjuntos,
                verAdjuntos ? adjuntos : List.of(), verTrazas ? trazas : List.of(), detalle ? relacionadas : List.of());
    }
}
