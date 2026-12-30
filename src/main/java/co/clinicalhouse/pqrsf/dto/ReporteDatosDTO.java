package co.clinicalhouse.pqrsf.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Datos con los que se arman los reportes: una fila por solicitud, sin datos personales. Los nombres son los mismos de las
 * bandejas para que un filtro sirva en los dos lados. Un módulo en {@code null} es uno que el usuario no puede ver.
 */
public record ReporteDatosDTO(List<PqrsfItem> pqrsf, List<ReintegroItem> reintegros, List<TutelaItem> tutelas, List<EncuestaItem> satisfaccion) {

    /**
     * Cuánto se tardó una solicitud, en minutos corridos desde que empezó a contar.
     * {@code aTiempo}: si se respondió antes del límite; {@code null} si sigue abierta o no tiene plazo.
     */
    public record Tiempos(LocalDateTime inicio, LocalDateTime solucionada, Long minutosRevision, Long minutosSolucion, Boolean aTiempo) {}

    public record PqrsfItem(LocalDateTime fechaRadicacion, String tipoSolicitud, String nivelRiesgo, String sede, String area,
                            String responsableAsignado, String estado, String nivelSemaforo, String pacEntidad, String medioRespuesta,
                            String origen, String enteControl, Tiempos tiempos) {}

    public record ReintegroItem(LocalDateTime fechaRadicacion, String sede, String responsableAsignado, String estado, String urgencia,
                                String servicioAdquirido, String pagadorTipoPersona, String origen, Tiempos tiempos) {}

    public record TutelaItem(LocalDateTime fechaRadicacion, String tipo, String clase, String entidad, String sede,
                             String responsableAsignado, String estado, String nivelSemaforo, String origen, Tiempos tiempos) {}

    public record EncuestaItem(LocalDateTime fechaRegistro, String sede, String servicio, String entidad, String profesional,
                               String atencionAsistencial, String atencionAsistencial2, String canales, String experienciaGlobal,
                               String recomendaria, String origen) {}
}
