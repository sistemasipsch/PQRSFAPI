package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.SolucionDTO;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.PqrsfAdjunto;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.model.ReintegroAdjunto;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.PqrsfRepository;
import co.clinicalhouse.pqrsf.repository.ReintegroRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reúne la solución de una solicitud: con qué consecutivo salió, quién la cerró, qué se respondió y qué archivos se enviaron. */
@Service
public class SolucionService {

    private static final String SOLUCIONADO = "solucionado";

    /** Respuestas anteriores a v24: el correo, el asunto y el mensaje (hasta 500 caracteres) solo quedaron en el texto de la trazabilidad. */
    private static final Pattern ANTERIOR = Pattern.compile("^Respuesta enviada por correo a (\\S+)(?: \\(modo simulación\\))?"
            + "(?: \\| Consecutivo de respuesta: \\S+)? \\| Asunto: (.*?)(?: \\| Archivos enviados: .*?)? \\| (.*)$", Pattern.DOTALL);
    private static final Pattern NUMERO = Pattern.compile("(?: \\| )?Consecutivo de respuesta: \\S+$");

    private record Movimiento(Long id, LocalDateTime fecha, String anterior, String nuevo, String observacion, String usuario,
                              String correo, String asunto, String mensaje) {
        boolean cierra() { return SOLUCIONADO.equalsIgnoreCase(nuevo) && !SOLUCIONADO.equalsIgnoreCase(anterior); }
    }

    private record ArchivoEnviado(LocalDateTime subido, SolucionDTO.Archivo archivo) {}

    private final PqrsfRepository pqrsfs;
    private final ReintegroRepository reintegros;
    private final UsuarioRepository usuarios;
    private final co.clinicalhouse.pqrsf.repository.TutelaRepository tutelas;

    public SolucionService(PqrsfRepository pqrsfs, ReintegroRepository reintegros, UsuarioRepository usuarios,
                           co.clinicalhouse.pqrsf.repository.TutelaRepository tutelas) {
        this.tutelas = tutelas;
        this.pqrsfs = pqrsfs;
        this.reintegros = reintegros;
        this.usuarios = usuarios;
    }

    @Transactional(readOnly = true)
    public SolucionDTO dePqrsf(Long id, boolean conArchivos) {
        Pqrsf p = pqrsfs.findById(id).orElseThrow(() -> new RuntimeException("PQRSF no encontrada con ID: " + id));
        List<ArchivoEnviado> archivos = !conArchivos ? List.of() : p.getAdjuntos().stream().filter(PqrsfAdjunto::isEnRespuesta)
                .map(a -> new ArchivoEnviado(a.getSubidoEl(), new SolucionDTO.Archivo(a.getId(), a.getNombreOriginal(), a.getNombreAlmacenado(),
                        a.getTipoMime(), a.getTamanoBytes()))).toList();
        return armar(p.getConsecutivo(), p.getConsecutivoRespuesta(), p.getInicioPlazo(), SlaPolicy.evaluar(p).fechaLimite(),
                p.getTrazas().stream().map(t -> new Movimiento(t.getId(), t.getFechaRegistro(), t.getEstadoAnterior(), t.getEstadoNuevo(),
                        t.getObservacion(), t.getUsuarioResponsable(), t.getCorreoDestino(), t.getAsunto(), t.getMensaje())).toList(), archivos);
    }

    @Transactional(readOnly = true)
    public SolucionDTO deReintegro(Long id, boolean conArchivos) {
        Reintegro r = reintegros.findById(id).orElseThrow(() -> new RuntimeException("No se encontró la solicitud de reintegro."));
        List<ArchivoEnviado> archivos = !conArchivos ? List.of() : r.getAdjuntos().stream()
                .filter(a -> ReintegroAdjunto.RESPUESTA.equals(a.getTipoDocumento()))
                .map(a -> new ArchivoEnviado(a.getSubidoEl(), new SolucionDTO.Archivo(a.getId(), a.getNombreOriginal(), a.getNombreAlmacenado(),
                        a.getTipoMime(), a.getTamanoBytes()))).toList();
        return armar(r.getConsecutivo(), r.getConsecutivoRespuesta(), r.getFechaRadicacion(), null,
                r.getTrazas().stream().map(t -> new Movimiento(t.getId(), t.getFechaRegistro(), t.getEstadoAnterior(), t.getEstadoNuevo(),
                        t.getObservacion(), t.getUsuarioResponsable(), t.getCorreoDestino(), t.getAsunto(), t.getMensaje())).toList(), archivos);
    }

    @Transactional(readOnly = true)
    public SolucionDTO deTutela(Long id, boolean conArchivos) {
        var t = tutelas.findById(id).orElseThrow(() -> new RuntimeException("No se encontró la tutela."));
        List<ArchivoEnviado> archivos = !conArchivos ? List.of() : t.getAdjuntos().stream()
                .filter(a -> co.clinicalhouse.pqrsf.model.TutelaAdjunto.RESPUESTA.equals(a.getTipoDocumento()))
                .map(a -> new ArchivoEnviado(a.getSubidoEl(), new SolucionDTO.Archivo(a.getId(), a.getNombreOriginal(), a.getNombreAlmacenado(),
                        a.getTipoMime(), a.getTamanoBytes()))).toList();
        return armar(t.getConsecutivo(), t.getConsecutivoRespuesta(), t.getFechaRecepcion(), t.getFechaLimite(),
                t.getTrazas().stream().map(m -> new Movimiento(m.getId(), m.getFechaRegistro(), m.getEstadoAnterior(), m.getEstadoNuevo(),
                        m.getObservacion(), m.getUsuarioResponsable(), m.getCorreoDestino(), m.getAsunto(), m.getMensaje())).toList(), archivos);
    }

    private SolucionDTO armar(String radicado, String numero, LocalDateTime desde, LocalDateTime limite, List<Movimiento> trazas,
                              List<ArchivoEnviado> archivos) {
        List<Movimiento> salidas = trazas.stream().map(SolucionService::completar).filter(m -> m.mensaje() != null || m.cierra())
                .sorted(Comparator.comparing(Movimiento::fecha).thenComparing(Movimiento::id)).toList();
        List<ArchivoEnviado> pendientes = new ArrayList<>(archivos);
        List<SolucionDTO.Respuesta> respuestas = new ArrayList<>();
        for (int i = 0; i < salidas.size(); i++) {
            Movimiento m = salidas.get(i);
            boolean ultima = i == salidas.size() - 1;
            // Los archivos se guardan justo antes que el movimiento de su respuesta
            List<ArchivoEnviado> suyos = pendientes.stream().filter(a -> ultima || !a.subido().isAfter(m.fecha())).toList();
            pendientes.removeAll(suyos);
            respuestas.add(new SolucionDTO.Respuesta(m.id(), m.fecha(), nombre(m.usuario()), m.correo(), m.asunto(), m.mensaje(),
                    m.mensaje() == null ? nota(m.observacion()) : null, m.cierra(), suyos.stream().map(ArchivoEnviado::archivo).toList()));
        }
        SolucionDTO.Respuesta cierre = respuestas.stream().filter(SolucionDTO.Respuesta::cierre).reduce((a, b) -> b).orElse(null);
        return new SolucionDTO(radicado, numero, desde, limite, cierre == null ? null : cierre.fecha(),
                cierre == null ? null : cierre.funcionario(), respuestas);
    }

    private static Movimiento completar(Movimiento m) {
        if (m.mensaje() != null || m.observacion() == null) return m;
        Matcher x = ANTERIOR.matcher(m.observacion());
        return !x.matches() ? m : new Movimiento(m.id(), m.fecha(), m.anterior(), m.nuevo(), m.observacion(), m.usuario(), x.group(1), x.group(2), x.group(3));
    }

    /** El consecutivo ya se muestra aparte. */
    private static String nota(String observacion) {
        String n = observacion == null ? "" : NUMERO.matcher(observacion).replaceFirst("").trim();
        return n.isEmpty() ? null : n;
    }

    private String nombre(String correo) {
        return usuarios.findByCorreo(correo).map(Usuario::getNombre).orElse(correo);
    }
}
