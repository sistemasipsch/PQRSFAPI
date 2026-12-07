package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.RespuestaCorreoDTO;

import co.clinicalhouse.pqrsf.dto.DashboardStatsDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfRequestDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO;
import co.clinicalhouse.pqrsf.dto.PqrsfStatusChangeDTO;
import co.clinicalhouse.pqrsf.dto.ReporteSiauDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface PqrsfService {
    PqrsfResponseDTO radicar(PqrsfRequestDTO requestDTO, List<MultipartFile> adjuntos,
                             String ipOrigen, String userAgent);
    /** area: nombre del área, "sin-area" para las que no tienen, o "todos"/null para no filtrar. */
    /** alcance: sedes que ve el usuario (null = todas). sede: filtro de la bandeja ("sin-sede" = sin sede). */
    Page<PqrsfResponseDTO> listar(String estado, String responsable, String area, String sede, String termino,
                                  Pageable pageable, java.util.Set<String> alcance);
    PqrsfResponseDTO obtenerPorId(Long id, String usuarioAuditoria, String ipOrigen);
    PqrsfResponseDTO obtenerPorConsecutivo(String consecutivo);
    PqrsfResponseDTO cambiarEstado(Long id, PqrsfStatusChangeDTO dto,
                                   String usuarioResponsable, String ipOrigen, String userAgent);
    PqrsfResponseDTO asignarResponsable(Long id, String responsable, String observacion,
                                       String usuarioResponsable, String ipOrigen, String userAgent);
    PqrsfResponseDTO responderPorCorreo(Long id, RespuestaCorreoDTO dto, String usuarioResponsable,
                                        String ipOrigen, String userAgent);
    DashboardStatsDTO obtenerEstadisticas(java.util.Set<String> alcance);
    ReporteSiauDTO generarReporte(String fechaDesde, String fechaHasta, java.util.Set<String> alcance);

    /** Asigna (o quita, con null/vacío) el área / servicio involucrado. */
    PqrsfResponseDTO asignarArea(Long id, String area, String usuarioResponsable, String ipOrigen, String userAgent);

    /** Asigna (o quita, con vacío) la sede de la solicitud. */
    PqrsfResponseDTO asignarSede(Long id, String sede, String usuarioResponsable, String ipOrigen, String userAgent);

    /** Sede de la solicitud (para validar que el usuario la pueda ver). */
    String sedeDe(Long id);

    /** Todas las solicitudes radicadas en el periodo (para exportar el detalle de SLA). */
    List<PqrsfResponseDTO> exportar(String fechaDesde, String fechaHasta, java.util.Set<String> alcance);
}
