package co.clinicalhouse.pqrsf.dto;

import co.clinicalhouse.pqrsf.model.NombrePersona;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import co.clinicalhouse.pqrsf.model.ReintegroTraza;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Solicitud de reintegro tal como la ven el panel y el ciudadano (comprobante).
 * Adjuntos y trazas solo se incluyen en el detalle (en la lista van vacíos).
 */
public record ReintegroResponseDTO(
        Long id,
        String consecutivo,
        LocalDate fechaRecepcion,
        LocalDateTime fechaRadicacion,
        LocalDateTime fechaActualizacion,
        String pagadorTipoPersona,
        Nombre pagador,
        Nombre pagadorRepresentante,
        String terceroTipoPersona,
        Nombre tercero,
        Nombre terceroRepresentante,
        String titularTipoPersona,
        Nombre titular,
        String pagadorNombre,
        String pagadorRepresentanteLegal,
        String pagadorTipoDocumento,
        String pagadorNumeroDocumento,
        String pagadorCorreo,
        String pagadorTelefono,
        String servicioAdquirido,
        String numeroFactura,
        String motivo,
        String terceroNombre,
        String terceroRepresentanteLegal,
        String terceroTipoDocumento,
        String terceroNumeroDocumento,
        String titularNombre,
        String titularTipoDocumento,
        String titularNumeroDocumento,
        String banco,
        String tipoCuenta,
        String numeroCuenta,
        String estado,
        String responsableAsignado,
        String sede,
        int totalAdjuntos,
        List<Adjunto> adjuntos,
        List<Traza> trazas
) {

    /** Nombre por partes de una persona natural (null para personas jurídicas o solicitudes anteriores). */
    public record Nombre(String primerApellido, String segundoApellido, String primerNombre, String segundoNombre) {
        static Nombre de(NombrePersona n) {
            return n == null ? null
                    : new Nombre(n.getPrimerApellido(), n.getSegundoApellido(), n.getPrimerNombre(), n.getSegundoNombre());
        }
    }

    public record Adjunto(Long id, String tipoDocumento, String nombreOriginal, String nombreAlmacenado,
                          String tipoMime, Long tamanoBytes) {
        static Adjunto de(ReintegroAdjunto a) {
            return new Adjunto(a.getId(), a.getTipoDocumento(), a.getNombreOriginal(), a.getNombreAlmacenado(),
                    a.getTipoMime(), a.getTamanoBytes());
        }
    }

    public record Traza(Long id, String estadoAnterior, String estadoNuevo, String observacion,
                        String usuarioResponsable, LocalDateTime fechaRegistro) {
        static Traza de(ReintegroTraza t) {
            return new Traza(t.getId(), t.getEstadoAnterior(), t.getEstadoNuevo(), t.getObservacion(),
                    t.getUsuarioResponsable(), t.getFechaRegistro());
        }
    }

    /** @param completo true para incluir adjuntos y trazabilidad (detalle). */
    public static ReintegroResponseDTO de(Reintegro r, boolean completo) {
        return new ReintegroResponseDTO(
                r.getId(), r.getConsecutivo(), r.getFechaRecepcion(), r.getFechaRadicacion(), r.getFechaActualizacion(),
                r.getPagadorTipoPersona(), Nombre.de(r.getPagador()), Nombre.de(r.getPagadorRepresentante()),
                r.getTerceroTipoPersona(), Nombre.de(r.getTercero()), Nombre.de(r.getTerceroRepresentante()),
                r.getTitularTipoPersona(), Nombre.de(r.getTitular()),
                r.getPagadorNombre(), r.getPagadorRepresentanteLegal(), r.getPagadorTipoDocumento(),
                r.getPagadorNumeroDocumento(), r.getPagadorCorreo(), r.getPagadorTelefono(),
                r.getServicioAdquirido(), r.getNumeroFactura(), r.getMotivo(),
                r.getTerceroNombre(), r.getTerceroRepresentanteLegal(), r.getTerceroTipoDocumento(), r.getTerceroNumeroDocumento(),
                r.getTitularNombre(), r.getTitularTipoDocumento(), r.getTitularNumeroDocumento(),
                r.getBanco(), r.getTipoCuenta(), r.getNumeroCuenta(),
                r.getEstado(), r.getResponsableAsignado(), r.getSede(),
                r.getAdjuntos().size(),
                completo ? r.getAdjuntos().stream().map(Adjunto::de).toList() : List.of(),
                completo ? r.getTrazas().stream().map(Traza::de).toList() : List.of()
        );
    }
}
