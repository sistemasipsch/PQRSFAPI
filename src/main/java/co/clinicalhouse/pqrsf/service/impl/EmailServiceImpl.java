package co.clinicalhouse.pqrsf.service.impl;

import co.clinicalhouse.pqrsf.mail.EmailTemplates;
import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.service.EmailService;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import co.clinicalhouse.pqrsf.model.PqrsfAdjunto;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class EmailServiceImpl implements EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailServiceImpl.class);
    private static final ClassPathResource LOGO = new ClassPathResource("mail/logo-clinical-house.png");
    /** Gmail/Outlook rechazan mensajes de más de ~25 MB y los archivos crecen un tercio al enviarlos. */
    static final long MAX_ADJUNTOS_BYTES = 17L * 1024 * 1024;

    private final JavaMailSender mailSender;

    @Value("${app.mail.siau-chief-email:siau@clinicalhouse.co}")
    private String siauChiefEmail;

    @Value("${app.mail.from:siau@clinicalhouse.co}")
    private String mailFrom;

    @Value("${app.mail.enabled:true}")
    private boolean mailEnabled;

    @Value("${app.public-url:http://localhost:5173}")
    private String urlPublica;

    @Autowired(required = false)
    public EmailServiceImpl(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    @Override
    @Async
    public void enviarReciboRadicacionUsuario(Pqrsf pqrsf) {
        // Se envía al remitente y, si es distinto, también al paciente
        Set<String> destinos = new LinkedHashSet<>();
        agregarSiValido(destinos, pqrsf.getFamEmail());
        agregarSiValido(destinos, pqrsf.getPacEmail());

        if (destinos.isEmpty()) {
            log.warn("No hay correo para enviar la constancia de {}", pqrsf.getConsecutivo());
            return;
        }

        String asunto = "Recibimos su solicitud · Radicado " + pqrsf.getConsecutivo() + " | IPS Clinical House";
        String html = EmailTemplates.reciboCiudadano(pqrsf, urlPublica);
        destinos.forEach(d -> enviarSilencioso(d, asunto, html, List.of()));
    }

    @Override
    @Async
    public void responderCorreoRadicado(co.clinicalhouse.pqrsf.dto.PqrsfResponseDTO pqrsf, String destino, String asunto, String mensajeId,
                                        List<String> faltantes) {
        String original = asunto.replaceAll("[\\r\\n]", " ").replaceFirst("(?i)^(re\\s*:\\s*)+", "").trim();
        String nuevo = (original.isEmpty() ? "" : "Re: " + original + " · ") + "Radicado " + pqrsf.getConsecutivo();
        // Queda en la misma conversación, y las respuestas automáticas del otro lado no le contestan
        Map<String, String> encabezados = Map.of("In-Reply-To", mensajeId, "References", mensajeId, "Auto-Submitted", "auto-replied");
        enviarSilencioso(destino, nuevo, EmailTemplates.radicadoPorCorreo(pqrsf, faltantes, urlPublica), List.of(), false, encabezados);
    }

    @Override
    @Async
    public void enviarNotificacionTrazaJefeSiau(Pqrsf pqrsf) {
        List<PqrsfAdjunto> archivos = pqrsf.getAdjuntos() == null ? List.of() : pqrsf.getAdjuntos();
        avisarConArchivos(pqrsf.getConsecutivo(), asuntoJefe(pqrsf), EmailTemplates.notificacionJefe(pqrsf, urlPublica),
                archivos.stream().map(a -> adjunto(a.getNombreOriginal(), a.getRutaAlmacenamiento())).toList());
    }

    private static Adjunto adjunto(String nombre, String ruta) {
        return new Adjunto(nombre, new File(ruta == null ? "" : ruta));
    }

    /** Aviso al SIAU con los archivos de la solicitud. Si no caben en un correo, los demás van en otros, para que lleguen todos. */
    private void avisarConArchivos(String consecutivo, String asunto, String html, List<Adjunto> archivos) {
        List<List<Adjunto>> correos = repartir(consecutivo, archivos);
        enviarSilencioso(siauChiefEmail, asunto, html, correos.get(0));
        for (int i = 1; i < correos.size(); i++) {
            enviarSilencioso(siauChiefEmail, asuntoDeMas(asunto, i, correos.size()), masArchivos(consecutivo, correos.get(i)), correos.get(i));
        }
    }

    private static String asuntoDeMas(String asunto, int i, int total) {
        return asunto + " · archivos (correo " + (i + 1) + " de " + total + ")";
    }

    private String masArchivos(String consecutivo, List<Adjunto> archivos) {
        return EmailTemplates.masArchivos(consecutivo, archivos.stream().map(Adjunto::nombre).toList(), urlPublica);
    }

    /** Los archivos que se pueden enviar, repartidos en los correos que hagan falta (siempre hay al menos uno, aunque vaya vacío). */
    private static List<List<Adjunto>> repartir(String consecutivo, List<Adjunto> archivos) {
        List<List<Adjunto>> correos = new ArrayList<>(List.of(new ArrayList<>()));
        long total = 0;
        for (Adjunto a : archivos) {
            long peso = a.archivo().length();
            if (!a.archivo().isFile() || peso > MAX_ADJUNTOS_BYTES) {
                log.warn("El archivo {} de {} no va en el correo ({}): se consulta en el panel", a.nombre(), consecutivo,
                        a.archivo().isFile() ? "pesa demasiado" : "no está en el servidor");
                continue;
            }
            if (total + peso > MAX_ADJUNTOS_BYTES) {
                correos.add(new ArrayList<>());
                total = 0;
            }
            correos.get(correos.size() - 1).add(a);
            total += peso;
        }
        return correos;
    }

    @Override
    @Async
    public void enviarNotificacionCambioEstado(Pqrsf pqrsf, String estadoAnterior, String nuevoEstado, String observacion) {
        String destino = pqrsf.getFamEmail() != null && !pqrsf.getFamEmail().isBlank() ? pqrsf.getFamEmail() : pqrsf.getPacEmail();
        if (destino == null || !destino.contains("@")) return; // las que llegan por correo pueden no traerlo

        String asunto = "Su solicitud " + pqrsf.getConsecutivo() + " cambió a: " + nuevoEstado;
        enviarSilencioso(destino, asunto, EmailTemplates.cambioEstado(pqrsf, estadoAnterior, nuevoEstado, observacion, urlPublica), List.of());
    }

    @Override
    @Async
    public void enviarReciboReintegro(Reintegro r) {
        if (r.getPagadorCorreo() == null || !r.getPagadorCorreo().contains("@")) return;
        String asunto = "Recibimos su solicitud de reintegro · Radicado " + r.getConsecutivo() + " | IPS Clinical House";
        enviarSilencioso(r.getPagadorCorreo(), asunto, EmailTemplates.reciboReintegro(r, urlPublica), List.of());
    }

    @Override
    @Async
    public void enviarNotificacionReintegroJefeSiau(Reintegro r) {
        avisarConArchivos(r.getConsecutivo(), asuntoJefe(r), EmailTemplates.notificacionJefeReintegro(r, urlPublica),
                r.getAdjuntos().stream().map(a -> adjunto(a.getNombreOriginal(), a.getRutaAlmacenamiento())).toList());
    }

    @Override
    public Reenvio reenviarAvisoReintegro(Reintegro r) {
        // Solo los documentos de la solicitud, como en el correo original: los de la respuesta son del solicitante
        return reenviar(r.getConsecutivo(), asuntoJefe(r), EmailTemplates.notificacionJefeReintegro(r, urlPublica), r.getAdjuntos().stream()
                .filter(a -> !co.clinicalhouse.pqrsf.model.ReintegroAdjunto.RESPUESTA.equals(a.getTipoDocumento()))
                .map(a -> adjunto(a.getNombreOriginal(), a.getRutaAlmacenamiento())).toList());
    }

    @Override
    public Reenvio reenviarAvisoPqrsf(Pqrsf p) {
        List<PqrsfAdjunto> archivos = p.getAdjuntos() == null ? List.of() : p.getAdjuntos();
        return reenviar(p.getConsecutivo(), asuntoJefe(p), EmailTemplates.notificacionJefe(p, urlPublica), archivos.stream()
                .filter(a -> !a.isEnRespuesta()).map(a -> adjunto(a.getNombreOriginal(), a.getRutaAlmacenamiento())).toList());
    }

    /** Envía otra vez el correo completo a la jefe del SIAU. Si tenía archivos y ninguno se puede enviar, no sale: llegaría incompleto. */
    private Reenvio reenviar(String consecutivo, String asuntoOriginal, String html, List<Adjunto> archivos) {
        if (!correoHabilitado()) throw new IllegalStateException("El envío de correos está desactivado en el sistema.");
        List<List<Adjunto>> correos = repartir(consecutivo, archivos);
        List<Adjunto> incluidos = correos.stream().flatMap(List::stream).toList();
        if (incluidos.isEmpty() && !archivos.isEmpty()) {
            throw new IllegalArgumentException("No se reenvió: los archivos de " + consecutivo + " no están en el servidor o pesan demasiado para el correo.");
        }
        String asunto = "Reenvío: " + asuntoOriginal;
        try {
            enviar(siauChiefEmail, asunto, html, correos.get(0), false, AVISO);
            for (int i = 1; i < correos.size(); i++) {
                enviar(siauChiefEmail, asuntoDeMas(asunto, i, correos.size()), masArchivos(consecutivo, correos.get(i)), correos.get(i), false, AVISO);
            }
        } catch (Exception e) {
            log.error("No se pudo reenviar el aviso de {}: {}", consecutivo, e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
        return new Reenvio(siauChiefEmail, incluidos.size(),
                archivos.stream().filter(a -> !incluidos.contains(a)).map(Adjunto::nombre).toList());
    }

    private static String asuntoJefe(Reintegro r) {
        return "[SIAU] Nueva solicitud de reintegro " + r.getConsecutivo();
    }

    /** Asunto escaneable desde la bandeja: tipo, radicado y riesgo. */
    private static String asuntoJefe(Pqrsf pqrsf) {
        SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(pqrsf);
        String tipo = pqrsf.getTipoSolicitud() == null ? "PQRSF" : pqrsf.getTipoSolicitud().replaceFirst("^\\([A-Z]\\)\\s*", "");
        return "[SIAU] " + (sla.riesgo() == SlaPolicy.NivelRiesgo.VITAL ? "URGENTE · " : "")
                + (tipo.toLowerCase().startsWith("reclamo") ? "Nuevo " : "Nueva ") + tipo + " " + pqrsf.getConsecutivo()
                + " · " + sla.riesgo().getEtiqueta();
    }

    @Override
    @Async
    public void enviarCambioEstadoReintegro(Reintegro r, String estadoAnterior, String nuevoEstado, String observacion) {
        if (r.getPagadorCorreo() == null || !r.getPagadorCorreo().contains("@")) return;
        String asunto = "Su solicitud de reintegro " + r.getConsecutivo() + " cambió a: " + nuevoEstado;
        enviarSilencioso(r.getPagadorCorreo(), asunto,
                EmailTemplates.cambioEstadoReintegro(r, estadoAnterior, nuevoEstado, observacion, urlPublica), List.of());
    }

    @Override
    @Async
    public void enviarNotificacionEncuestaJefeSiau(EncuestaSatisfaccion e) {
        String asunto = "[SIAU] Nueva encuesta de satisfacción " + e.getConsecutivo() + " - " + e.getPacienteNombre();
        enviarSilencioso(siauChiefEmail, asunto, EmailTemplates.notificacionEncuesta(e, urlPublica), List.of());
    }

    @Override
    @Async
    public void enviarCodigoRecuperacion(String destinoCorreo, String nombreUsuario, String codigo) {
        if (destinoCorreo == null || destinoCorreo.isBlank()) return;
        String asunto = "Su código de verificación del panel SIAU";
        enviarSilencioso(destinoCorreo, asunto, EmailTemplates.codigoRecuperacion(nombreUsuario, codigo), List.of(), true);
    }

    @Override
    public boolean enviarCancelacionCorreo(String destino, String asunto, String mensaje, String mensajeId, co.clinicalhouse.pqrsf.mail.Firma firma) {
        if (!correoHabilitado()) {
            log.info("[SIMULACIÓN CORREO] Cancelación a {} | Asunto: {}", destino, asunto);
            return false;
        }
        try {
            enviar(destino, asunto, EmailTemplates.solicitudCancelada(mensaje, urlPublica, firma), List.of(), false,
                    Map.of("In-Reply-To", mensajeId, "References", mensajeId));
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la cancelación a {}: {}", destino, e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
    }

    @Override
    @Async
    public void enviarAvisoSalaEspera(co.clinicalhouse.pqrsf.dto.SolicitudCorreoDTO c) {
        String asunto = c.asunto() == null ? "" : c.asunto().replaceAll("[\\r\\n]+", " ").trim();
        // Puede llegar al mismo buzón que se revisa: marcado como automático, nunca se toma por una PQRSF
        enviarSilencioso(siauChiefEmail, "[SIAU] Correo por revisar en la sala de espera" + (asunto.isEmpty() ? "" : ": " + asunto),
                EmailTemplates.avisoSalaEspera(c, urlPublica), List.of(), true, Map.of("Auto-Submitted", "auto-generated"));
    }

    @Override
    @Async
    public void enviarAsignacion(Pqrsf pqrsf, String destino, String nombre, String asignadaPor) {
        enviarSilencioso(destino, "Le asignaron la " + pqrsf.getConsecutivo(), EmailTemplates.asignacion(pqrsf, nombre, asignadaPor, urlPublica), List.of(), true);
    }

    @Override
    public boolean correoHabilitado() {
        return mailEnabled && mailSender != null;
    }

    @Override
    public boolean enviarAlertaSemaforo(String destino, String asunto, String html) {
        if (!correoHabilitado()) return false;
        try {
            enviar(destino, asunto, html, List.of(), true);
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la alerta del semáforo a {}: {}", destino, e.getMessage());
            return false;
        }
    }

    @Override
    public boolean enviarRespuestaCiudadano(Pqrsf pqrsf, String destino, String asunto, String mensaje,
                                            co.clinicalhouse.pqrsf.mail.Firma firma, List<PqrsfAdjunto> archivos) {
        String html = EmailTemplates.respuestaCiudadano(pqrsf, mensaje, urlPublica, firma);
        if (!mailEnabled || mailSender == null) {
            log.info("[SIMULACIÓN CORREO] Respuesta a {} | Asunto: {}", destino, asunto);
            return false;
        }
        try {
            enviar(destino, asunto, html, archivos.stream().map(a -> new Adjunto(a.getNombreOriginal(), new File(a.getRutaAlmacenamiento()))).toList(), false);
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la respuesta a {}: {}", destino, e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
    }

    @Override
    public boolean enviarSolucionReintegro(Reintegro r, String asunto, String mensaje, co.clinicalhouse.pqrsf.mail.Firma firma,
                                           List<co.clinicalhouse.pqrsf.model.ReintegroAdjunto> archivos) {
        if (!correoHabilitado()) {
            log.info("[SIMULACIÓN CORREO] Solución del reintegro {} a {}", r.getConsecutivo(), r.getPagadorCorreo());
            return false;
        }
        try {
            enviar(r.getPagadorCorreo(), asunto, EmailTemplates.solucionReintegro(r, mensaje, urlPublica, firma),
                    archivos.stream().map(a -> new Adjunto(a.getNombreOriginal(), new File(a.getRutaAlmacenamiento()))).toList(), false);
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la solución del reintegro {}: {}", r.getConsecutivo(), e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
    }

    /** Los avisos pueden llegar al mismo buzón que se revisa: marcados como automáticos, nunca se toman por algo nuevo. */
    private static final Map<String, String> AVISO = Map.of("Auto-Submitted", "auto-generated");

    @Override
    @Async
    public void enviarAvisoTutela(co.clinicalhouse.pqrsf.dto.TutelaResponseDTO t) {
        String que = t.tipo() == null ? "Correo de una entidad pública" : t.tipo();
        enviarSilencioso(siauChiefEmail, "[SIAU] URGENTE · " + que + (t.consecutivo() != null ? " " + t.consecutivo() : " por revisar en la sala de espera")
                + " · " + t.tiempoRespuestaTexto(), EmailTemplates.avisoTutela(t, urlPublica), List.of(), true, AVISO);
    }

    @Override
    @Async
    public void enviarAsignacionTutela(co.clinicalhouse.pqrsf.dto.TutelaResponseDTO t, String destino, String nombre, String asignadaPor) {
        enviarSilencioso(destino, "Le asignaron " + (t.consecutivo() != null ? "la " + t.consecutivo() : "una tutela en la sala de espera"),
                EmailTemplates.asignacionTutela(t, nombre, asignadaPor, urlPublica), List.of(), true, AVISO);
    }

    @Override
    public boolean enviarSolucionTutela(co.clinicalhouse.pqrsf.model.Tutela t, String asunto, String mensaje, co.clinicalhouse.pqrsf.mail.Firma firma,
                                        List<co.clinicalhouse.pqrsf.model.TutelaAdjunto> archivos) {
        if (!correoHabilitado()) {
            log.info("[SIMULACIÓN CORREO] Respuesta de {} a {}", t.getConsecutivo(), t.getCorreoEntidad());
            return false;
        }
        try {
            enviar(t.getCorreoEntidad(), asunto, EmailTemplates.solucionTutela(t, mensaje, urlPublica, firma),
                    archivos.stream().map(a -> new Adjunto(a.getNombreOriginal(), new File(a.getRutaAlmacenamiento()))).toList(), false);
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la respuesta de {}: {}", t.getConsecutivo(), e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
    }

    @Override
    public boolean enviarSolicitudInterna(co.clinicalhouse.pqrsf.model.Salida s, co.clinicalhouse.pqrsf.mail.Firma firma) {
        String asunto = s.getConsecutivo() + " · " + s.getAsunto();
        String html = EmailTemplates.solicitudInterna(s, urlPublica, firma);
        if (!mailEnabled || mailSender == null) {
            log.info("[SIMULACIÓN CORREO] Solicitud interna {} a {}", s.getConsecutivo(), s.getCorreoDestino());
            return false;
        }
        try {
            enviar(s.getCorreoDestino(), asunto, html,
                    s.getAdjuntos().stream().map(a -> new Adjunto(a.getNombreOriginal(), new File(a.getRutaAlmacenamiento()))).toList(), false,
                    s.getCopia() == null ? Map.of() : Map.of("Cc", s.getCopia()));
            return true;
        } catch (Exception e) {
            log.error("No se pudo enviar la solicitud interna {}: {}", s.getConsecutivo(), e.getMessage());
            throw new IllegalStateException(explicarError(e));
        }
    }

    // ---------------------------------------------------------------------

    private void enviarSilencioso(String to, String asunto, String html, List<Adjunto> adjuntos) {
        enviarSilencioso(to, asunto, html, adjuntos, false);
    }

    /** sencillo: correo automático sin logo ni «responder a» otra cuenta, para que los filtros no lo tomen por suplantación. */
    private void enviarSilencioso(String to, String asunto, String html, List<Adjunto> adjuntos, boolean sencillo) {
        enviarSilencioso(to, asunto, html, adjuntos, sencillo, Map.of());
    }

    private void enviarSilencioso(String to, String asunto, String html, List<Adjunto> adjuntos, boolean sencillo,
                                  Map<String, String> encabezados) {
        if (!mailEnabled || mailSender == null) {
            log.info("[SIMULACIÓN CORREO] Para: {} | Asunto: {} | Adjuntos: {}", to, asunto, adjuntos.size());
            return;
        }
        // Reintentos ante cortes momentáneos de conexión con el servidor SMTP (p. ej. "Couldn't connect to host")
        for (int intento = 1; intento <= MAX_INTENTOS_ENVIO; intento++) {
            try {
                enviar(to, asunto, html, adjuntos, sencillo, encabezados);
                return;
            } catch (Exception e) {
                boolean reintentable = esErrorDeConexion(e) && intento < MAX_INTENTOS_ENVIO;
                if (!reintentable) {
                    // No se propaga para no revertir la transacción de base de datos
                    log.error("No se pudo enviar correo a: {} (intento {}/{}). Error: {}", to, intento, MAX_INTENTOS_ENVIO, e.getMessage());
                    return;
                }
                log.warn("Fallo de conexión SMTP enviando a {} (intento {}/{}); se reintenta. Error: {}", to, intento, MAX_INTENTOS_ENVIO, e.getMessage());
                try {
                    Thread.sleep(3000L * intento);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private static final int MAX_INTENTOS_ENVIO = 3;

    private static boolean esErrorDeConexion(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof java.net.SocketTimeoutException || t instanceof java.net.ConnectException
                    || t instanceof java.net.UnknownHostException) return true;
            String m = String.valueOf(t.getMessage()).toLowerCase();
            if (m.contains("couldn't connect") || m.contains("connection failed") || m.contains("timed out")) return true;
        }
        return false;
    }

    private void enviar(String to, String asunto, String html, List<Adjunto> adjuntos, boolean sencillo) throws Exception {
        enviar(to, asunto, html, adjuntos, sencillo, Map.of());
    }

    private void enviar(String to, String asunto, String html, List<Adjunto> adjuntos, boolean sencillo,
                        Map<String, String> encabezados) throws Exception {
        MimeMessage message = mailSender.createMimeMessage();
        for (Map.Entry<String, String> e : encabezados.entrySet()) {
            // Lo importado como texto o documento no tiene Message-ID: un encabezado vacío o inventado suma puntos de spam
            boolean referencia = e.getKey().equals("In-Reply-To") || e.getKey().equals("References");
            if (!referencia || (e.getValue() != null && e.getValue().matches("<[^<>\\s]+@[^<>\\s]+>"))) message.setHeader(e.getKey(), e.getValue());
        }
        MimeMessageHelper helper = new MimeMessageHelper(message, MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED, "UTF-8");
        helper.setFrom(mailFrom, "SIAU IPS Clinical House");
        if (!sencillo) helper.setReplyTo(siauChiefEmail);
        helper.setTo(to.split("\\s*,\\s*"));
        helper.setSubject(asunto);
        // Texto plano + HTML: mejora la entrega (menos spam) y se lee en cualquier cliente
        helper.setText(EmailTemplates.aTextoPlano(html), html);
        // Logo en línea: se ve aunque el frontend no esté publicado en internet
        if (!sencillo && LOGO.exists()) {
            helper.addInline(EmailTemplates.CID_LOGO, LOGO, "image/png");
        }
        for (Adjunto a : adjuntos) {
            helper.addAttachment(a.nombre(), new FileSystemResource(a.archivo()));
        }
        mailSender.send(message);
        log.info("Correo enviado a: {} | Asunto: {} | Adjuntos: {}", to, asunto, adjuntos.size());
    }

    private record Adjunto(String nombre, File archivo) {}

    /** Traduce los errores SMTP más comunes a un mensaje que el funcionario pueda entender. */
    private String explicarError(Exception e) {
        String m = String.valueOf(e.getMessage()).toLowerCase();
        if (e instanceof org.springframework.mail.MailAuthenticationException
                || m.contains("authentication failed") || m.contains("535") || m.contains("username and password not accepted")) {
            return "No se pudo enviar el correo: Gmail rechazó la contraseña de la cuenta " + mailFrom
                    + ". Debe configurarse una contraseña de aplicación de Google. Avise al administrador del sistema.";
        }
        if (m.contains("connect") || m.contains("timed out") || m.contains("unknownhost")) {
            return "No se pudo enviar el correo: no hay conexión con el servidor de correo. Revise la conexión a internet e intente de nuevo.";
        }
        if (m.contains("invalid address") || m.contains("550") || m.contains("553")) {
            return "No se pudo enviar el correo: la dirección del destinatario no es válida o no existe.";
        }
        return "No se pudo enviar el correo: " + e.getMessage();
    }

    private static void agregarSiValido(Set<String> destinos, String correo) {
        if (correo != null && correo.contains("@")) {
            destinos.add(correo.trim().toLowerCase());
        }
    }
}
