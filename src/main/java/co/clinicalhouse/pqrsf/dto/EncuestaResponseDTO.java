package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import co.clinicalhouse.pqrsf.model.NombrePersona;

import java.time.LocalDateTime;

/** Encuesta de satisfacción tal como la ve el panel SIAU. */
public record EncuestaResponseDTO(
        Long id,
        String consecutivo,
        LocalDateTime fechaRegistro,
        String pacientePrimerApellido,
        String pacienteSegundoApellido,
        String pacientePrimerNombre,
        String pacienteSegundoNombre,
        String pacienteNombre,
        String tipoDocumento,
        String documento,
        String telefono,
        String entidad,
        String sede,
        String servicio,
        String profesional,
        String atencionAsistencial,
        String atencionAsistencial2,
        String canales,
        String experienciaGlobal,
        String recomendaria,
        String servicioMejorar,
        String expectativas,
        String origen,              // WEB | MANUAL
        String radicadoPorNombre    // funcionario que la registró (solo MANUAL)
) {
    /** Para la lista de quien no puede abrir las encuestas: sin teléfono ni comentarios del paciente. */
    public EncuestaResponseDTO sinDetalle() {
        return new EncuestaResponseDTO(id, consecutivo, fechaRegistro, pacientePrimerApellido, pacienteSegundoApellido, pacientePrimerNombre,
                pacienteSegundoNombre, pacienteNombre, tipoDocumento, documento, null, entidad,
                sede, servicio, profesional, atencionAsistencial, atencionAsistencial2, canales,
                experienciaGlobal, recomendaria, null, null, origen, radicadoPorNombre);
    }

    public static EncuestaResponseDTO de(EncuestaSatisfaccion e) {
        NombrePersona p = e.getPaciente();
        return new EncuestaResponseDTO(
                e.getId(), e.getConsecutivo(), e.getFechaRegistro(),
                p == null ? null : p.getPrimerApellido(), p == null ? null : p.getSegundoApellido(),
                p == null ? null : p.getPrimerNombre(), p == null ? null : p.getSegundoNombre(),
                e.getPacienteNombre(), e.getTipoDocumento(), e.getDocumento(), e.getTelefono(),
                e.getEntidad(), e.getSede(), e.getServicio(), e.getProfesional(),
                e.getAtencionAsistencial(), e.getAtencionAsistencial2(), e.getCanales(),
                e.getExperienciaGlobal(), e.getRecomendaria(), e.getServicioMejorar(), e.getExpectativas(),
                e.getOrigen(), e.getRadicadoPorNombre());
    }
}
