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

    /**
     * Radicación manual: un funcionario registra en el panel la solicitud que recibió (en ventanilla, por teléfono…).
     * Sede y área son obligatorias; quedan guardados quién radicó y quién asignó el área.
     */
    PqrsfResponseDTO radicarManual(PqrsfRequestDTO requestDTO, String area, List<MultipartFile> adjuntos,
                                   String usuarioRadicador, String ipOrigen, String userAgent);

    /** Radica una solicitud que llegó por correo. No envía la constancia: la respuesta al remitente la envía quien la acepta. */
    PqrsfResponseDTO radicarCorreo(PqrsfRequestDTO requestDTO, List<MultipartFile> adjuntos, RecepcionCorreo correo,
                                   String ipOrigen, String userAgent);

    /** Completa o corrige los datos de una solicitud recibida por correo. Claves: campos de la solicitud. */
    PqrsfResponseDTO completarDatos(Long id, java.util.Map<String, String> datos, String usuarioResponsable,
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
    PqrsfResponseDTO responderPorCorreo(Long id, RespuestaCorreoDTO dto, List<MultipartFile> files, String usuarioResponsable,
                                        String ipOrigen, String userAgent);
    DashboardStatsDTO obtenerEstadisticas(java.util.Set<String> alcance);
    ReporteSiauDTO generarReporte(String fechaDesde, String fechaHasta, java.util.Set<String> alcance);

    /** Asigna (o quita, con null/vacío) el área / servicio involucrado. */
    PqrsfResponseDTO asignarArea(Long id, String area, String usuarioResponsable, String ipOrigen, String userAgent);

    /** Asigna (o quita, con vacío) la sede de la solicitud. */
    PqrsfResponseDTO asignarSede(Long id, String sede, String usuarioResponsable, String ipOrigen, String userAgent);

    /** Deja en la trazabilidad que el usuario descargó la solicitud. formato: PDF o EXCEL. */
    PqrsfResponseDTO registrarDescarga(Long id, String formato, String usuario, String ipOrigen, String userAgent);

    /** Repite completo el correo a la jefe del SIAU, con los adjuntos, y lo deja en la trazabilidad. Devuelve el mensaje para el funcionario. */
    String reenviarAviso(Long id, String usuario, String ipOrigen, String userAgent);

    /** Sede de la solicitud (para validar que el usuario la pueda ver). */
    String sedeDe(Long id);

    /** Todas las solicitudes radicadas en el periodo (para exportar el detalle de SLA). */
    List<PqrsfResponseDTO> exportar(String fechaDesde, String fechaHasta, java.util.Set<String> alcance);
}
