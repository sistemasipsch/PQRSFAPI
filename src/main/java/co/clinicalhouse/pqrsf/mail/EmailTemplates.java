package co.clinicalhouse.pqrsf.mail;

import co.clinicalhouse.pqrsf.model.EncuestaSatisfaccion;
import co.clinicalhouse.pqrsf.model.Pqrsf;
import co.clinicalhouse.pqrsf.model.Reintegro;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import org.springframework.web.util.HtmlUtils;

import java.time.format.DateTimeFormatter;
import java.util.stream.Collectors;

/**
 * Plantillas HTML de los correos institucionales SIAU.
 * Paleta corporativa: blanco (predominante), gris, negro y azul.
 * Todo el contenido proveniente del usuario se escapa para evitar inyección de HTML.
 */
public final class EmailTemplates {

    private static final String AZUL = "#1062EA";
    private static final String NEGRO = "#111827";
    private static final String GRIS_TEXTO = "#4B5563";
    private static final String GRIS_SUAVE = "#6B7280";
    private static final String GRIS_BORDE = "#E5E7EB";
    private static final String GRIS_FONDO = "#F3F4F6";

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private EmailTemplates() {}

    // =====================================================================
    // 1. CORREO DE VERIFICACIÓN / CONSTANCIA AL CIUDADANO
    // =====================================================================
    public static String reciboCiudadano(Pqrsf p, String urlPublica) {
        String cuerpo =
                parrafo("Apreciado(a) <b>" + esc(nombreFamiliar(p)) + "</b>,") +
                parrafo("Hemos <b>recibido y radicado</b> su solicitud en el Servicio de Información y Atención al Usuario (SIAU) de IPS Clinical House. " +
                        "Conserve este número: le permitirá hacer seguimiento y lo citaremos en nuestra respuesta.") +
                destacado("Número de radicado", p.getConsecutivo(), "Radicado el " + p.getFechaRadicacion().format(FECHA)) +
                seccion("Resumen de su solicitud") +
                tabla(
                        fila("Tipo de solicitud", esc(tipoLimpio(p.getTipoSolicitud()))),
                        fila("Paciente", esc(nombrePaciente(p)) + "<br/><span style=\"color:" + GRIS_SUAVE + ";\">" + esc(p.getPacTipoDocumento()) + " " + esc(p.getPacNumeroDocumento()) + "</span>"),
                        fila("Entidad / EPS", esc(p.getPacEntidad())),
                        fila("Le responderemos por", esc(descripcionMedio(p))),
                        fila("Documentos adjuntos", p.getAdjuntos() == null || p.getAdjuntos().isEmpty() ? "Ninguno" : p.getAdjuntos().size() + " archivo(s)"),
                        fila("Estado actual", pill("Radicado"))
                ) +
                seccion("Descripción de la solicitud") +
                "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:13.5px;line-height:1.6;color:" + GRIS_TEXTO + ";white-space:pre-wrap;margin-bottom:18px;\">" + esc(resumir(p.getDescripcion(), 900)) + "</div>";

        return layout("Recibimos su solicitud", cuerpo, urlPublica);
    }

    // =====================================================================
    // 2. NOTIFICACIÓN DE NUEVA SOLICITUD A LA JEFE SIAU
    // =====================================================================
    public static String notificacionJefe(Pqrsf p, String urlPublica) {
        SlaPolicy.Evaluacion sla = SlaPolicy.evaluar(p);
        String colorRiesgo = switch (sla.riesgo()) {
            case VITAL -> "#B91C1C";
            case PRIORIZADO -> "#B45309";
            default -> AZUL;
        };
        String fondoRiesgo = switch (sla.riesgo()) {
            case VITAL -> "#FEF2F2";
            case PRIORIZADO -> "#FFFBEB";
            default -> "#EFF6FF";
        };

        int nAdjuntos = p.getAdjuntos() == null ? 0 : p.getAdjuntos().size();
        String adjuntos = nAdjuntos == 0
                ? "<span style=\"color:" + GRIS_SUAVE + ";\">Sin documentos adjuntos</span>"
                : p.getAdjuntos().stream()
                    .map(a -> "<li style=\"margin:2px 0;\">" + esc(a.getNombreOriginal()) + " <span style=\"color:" + GRIS_SUAVE + ";\">(" + Math.max(1, a.getTamanoBytes() / 1024) + " KB)</span></li>")
                    .collect(Collectors.joining("", "<ul style=\"margin:0;padding-left:18px;\">", "</ul>"))
                  + "<div style=\"font-size:12.5px;color:" + GRIS_SUAVE + ";margin-top:6px;\">Los archivos van adjuntos a este correo (si no superan 10 MB) y siempre están disponibles en el panel.</div>";

        String cuerpo =
                // Cabecera de alerta: tipo, radicado, riesgo y vencimiento
                "<div style=\"background:" + fondoRiesgo + ";border:1px solid " + colorRiesgo + ";border-left:5px solid " + colorRiesgo + ";border-radius:10px;padding:16px 18px;margin:0 0 22px;\">" +
                "<div style=\"font-size:12px;color:" + GRIS_SUAVE + ";text-transform:uppercase;letter-spacing:.5px;font-weight:600;\">Nueva " + esc(tipoLimpio(p.getTipoSolicitud())) + "</div>" +
                "<div style=\"font-size:24px;font-weight:700;color:" + NEGRO + ";margin:4px 0 8px;letter-spacing:.3px;\">" + esc(p.getConsecutivo()) + "</div>" +
                "<table role=\"presentation\" style=\"border-collapse:collapse;font-size:13.5px;\">" +
                "<tr><td style=\"padding:2px 14px 2px 0;color:" + GRIS_SUAVE + ";\">Nivel</td><td style=\"padding:2px 0;color:" + colorRiesgo + ";font-weight:700;\">" + sla.riesgo().getEtiqueta() + " &middot; " + sla.riesgo().getPlazoHoras() + " h</td></tr>" +
                "<tr><td style=\"padding:2px 14px 2px 0;color:" + GRIS_SUAVE + ";\">Radicada</td><td style=\"padding:2px 0;color:" + NEGRO + ";\">" + p.getFechaRadicacion().format(FECHA) + "</td></tr>" +
                "<tr><td style=\"padding:2px 14px 2px 0;color:" + GRIS_SUAVE + ";\">Vence</td><td style=\"padding:2px 0;color:" + NEGRO + ";font-weight:700;\">" + sla.fechaLimite().format(FECHA) + "</td></tr>" +
                "</table></div>" +
                seccion("Descripción de la solicitud") +
                "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;margin-bottom:20px;\">" + esc(p.getDescripcion()) + "</div>" +
                seccion("Paciente") +
                tabla(
                        fila("Nombre", "<b>" + esc(nombrePaciente(p)) + "</b>"),
                        fila("Documento", esc(p.getPacTipoDocumento()) + " " + esc(p.getPacNumeroDocumento())),
                        fila("EPS / Régimen", esc(p.getPacEntidad()) + " &middot; " + esc(p.getPacRegimen())),
                        fila("Población", esc(p.getPacPoblacion())),
                        fila("Teléfono", esc(p.getPacTelefono())),
                        fila("Correo", enlaceCorreo(p.getPacEmail())),
                        fila("Dirección", esc(p.getPacDireccion()))
                ) +
                seccion("Quien radica (familiar / acompañante)") +
                tabla(
                        fila("Nombre", esc(nombreFamiliar(p))),
                        fila("Documento", esc(p.getFamTipoDocumento()) + " " + esc(p.getFamNumeroDocumento())),
                        fila("Teléfono", esc(p.getFamTelefono())),
                        fila("Correo", enlaceCorreo(p.getFamEmail()))
                ) +
                seccion("Respuesta solicitada por") +
                parrafo("<b>" + esc(descripcionMedio(p)) + "</b>") +
                seccion("Adjuntos (" + nAdjuntos + ")") +
                "<div style=\"font-size:14px;color:" + GRIS_TEXTO + ";margin-bottom:24px;\">" + adjuntos + "</div>" +
                // Un enlace a localhost marca el correo como sospechoso (y no funciona fuera de este equipo):
                // el botón solo se incluye cuando el panel tiene una dirección pública.
                (esUrlPublica(urlPublica)
                        ? "<div style=\"text-align:center;margin:8px 0 4px;\">" + boton("Abrir en el panel SIAU", urlPublica + "/gestion") + "</div>"
                        : "");

        return layout("Nueva PQRSF por gestionar", cuerpo, urlPublica);
    }

    // =====================================================================
    // 3. CAMBIO DE ESTADO (CIUDADANO)
    // =====================================================================
    public static String cambioEstado(Pqrsf p, String estadoAnterior, String nuevoEstado, String observacion, String urlPublica) {
        String cuerpo =
                parrafo("Apreciado(a) usuario(a), su solicitud <b>" + esc(p.getConsecutivo()) + "</b> tiene una actualización:") +
                tabla(
                        fila("Estado anterior", esc(capitalizar(estadoAnterior))),
                        fila("Nuevo estado", pill(capitalizar(nuevoEstado)))
                ) +
                (observacion != null && !observacion.isBlank()
                        ? seccion("Observación") + "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;\">" + esc(observacion) + "</div>"
                        : "");
        return layout("Actualización de su solicitud", cuerpo, urlPublica);
    }

    // =====================================================================
    // 4. RESPUESTA OFICIAL AL CIUDADANO (ENVIADA DESDE EL PANEL)
    // =====================================================================
    public static String respuestaCiudadano(Pqrsf p, String mensaje, String urlPublica) {
        return respuestaCiudadano(p, mensaje, urlPublica, Firma.INSTITUCIONAL);
    }

    /** Respuesta firmada por el funcionario que la envía (su firma de Mi perfil). */
    public static String respuestaCiudadano(Pqrsf p, String mensaje, String urlPublica, Firma firma) {
        String cuerpo =
                parrafo("Apreciado(a) <b>" + esc(p.getFamPrimerNombre() + " " + p.getFamPrimerApellido()) + "</b>,") +
                parrafo("En atención a su solicitud con radicado <b>" + esc(p.getConsecutivo()) + "</b> (" + esc(p.getTipoSolicitud()) + "), le damos respuesta en los siguientes términos:") +
                "<div style=\"border-left:3px solid " + AZUL + ";padding:4px 0 4px 16px;margin:18px 0;font-size:14.5px;line-height:1.7;color:" + NEGRO + ";white-space:pre-wrap;\">" + esc(mensaje) + "</div>" +
                nota("Si tiene inquietudes adicionales, responda a este correo citando su número de radicado.");
        return layout("Respuesta a su solicitud", cuerpo, urlPublica, firma);
    }

    // =====================================================================
    // 5. CÓDIGO DE RECUPERACIÓN DE CONTRASEÑA
    // =====================================================================
    public static String codigoRecuperacion(String nombre, String codigo, String urlPublica) {
        String cuerpo =
                parrafo("Hola <b>" + esc(nombre != null ? nombre : "Funcionario SIAU") + "</b>,") +
                parrafo("Recibimos una solicitud para restablecer la contraseña de su cuenta del panel SIAU. Su código de seguridad es:") +
                "<div style=\"text-align:center;margin:24px 0;\"><span style=\"display:inline-block;background:" + NEGRO + ";color:#fff;font-size:30px;font-weight:700;letter-spacing:8px;padding:12px 26px;border-radius:10px;\">" + esc(codigo) + "</span></div>" +
                nota("El código vence en <b>15 minutos</b>. Si usted no hizo esta solicitud, ignore este correo y avise al administrador del sistema.");
        return layout("Código de seguridad", cuerpo, urlPublica);
    }

    // =====================================================================
    // 6. SOLICITUDES DE REINTEGRO
    // =====================================================================
    /** Constancia al solicitante con el número de radicado del reintegro. */
    public static String reciboReintegro(Reintegro r, String urlPublica) {
        String cuerpo =
                parrafo("Apreciado(a) <b>" + esc(r.getPagadorNombre()) + "</b>,") +
                parrafo("Hemos <b>recibido y radicado</b> su solicitud de reintegro. Una vez validados los documentos " +
                        "aportados, se procederá con el trámite correspondiente. Conserve este número para hacer seguimiento.") +
                destacado("Radicado de reintegro", r.getConsecutivo(), "Radicado el " + r.getFechaRadicacion().format(FECHA)) +
                seccion("Resumen de su solicitud") +
                tabla(
                        fila("Solicitante", esc(r.getPagadorNombre()) + "<br/><span style=\"color:" + GRIS_SUAVE + ";\">" + esc(r.getPagadorTipoDocumento()) + " " + esc(r.getPagadorNumeroDocumento()) + "</span>"),
                        fila("Servicio adquirido", esc(vacioComoGuion(r.getServicioAdquirido()))),
                        fila("Número de factura", esc(vacioComoGuion(r.getNumeroFactura()))),
                        fila("Cuenta para el reintegro", esc(r.getBanco()) + " &middot; " + esc(r.getTipoCuenta()) + " " + esc(enmascararCuenta(r.getNumeroCuenta()))),
                        fila("Documentos adjuntos", r.getAdjuntos().size() + " archivo(s)"),
                        fila("Estado actual", pill("Radicado"))
                );
        return layout("Recibimos su solicitud de reintegro", cuerpo, urlPublica);
    }

    /** Aviso de nueva solicitud de reintegro al SIAU. */
    public static String notificacionJefeReintegro(Reintegro r, String urlPublica) {
        boolean hayTercero = r.getTerceroNombre() != null && !r.getTerceroNombre().isBlank();
        String adjuntos = r.getAdjuntos().stream()
                .map(a -> "<li style=\"margin:2px 0;\"><b>" + esc(etiquetaDocumentoReintegro(a.getTipoDocumento())) + ":</b> " + esc(a.getNombreOriginal())
                        + " <span style=\"color:" + GRIS_SUAVE + ";\">(" + Math.max(1, a.getTamanoBytes() / 1024) + " KB)</span></li>")
                .collect(Collectors.joining("", "<ul style=\"margin:0;padding-left:18px;\">", "</ul>"));

        String cuerpo =
                "<div style=\"background:#EFF6FF;border:1px solid " + AZUL + ";border-left:5px solid " + AZUL + ";border-radius:10px;padding:16px 18px;margin:0 0 22px;\">" +
                "<div style=\"font-size:12px;color:" + GRIS_SUAVE + ";text-transform:uppercase;letter-spacing:.5px;font-weight:600;\">Nueva solicitud de reintegro</div>" +
                "<div style=\"font-size:24px;font-weight:700;color:" + NEGRO + ";margin:4px 0 8px;letter-spacing:.3px;\">" + esc(r.getConsecutivo()) + "</div>" +
                "<div style=\"font-size:13.5px;color:" + NEGRO + ";\">Radicada el " + r.getFechaRadicacion().format(FECHA) + "</div></div>" +
                seccion("Motivo del reintegro") +
                "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;margin-bottom:20px;\">" + esc(r.getMotivo()) + "</div>" +
                seccion("Quien realizó el pago") +
                tabla(
                        fila("Nombre", "<b>" + esc(r.getPagadorNombre()) + "</b>"),
                        fila("Representante legal", esc(vacioComoGuion(r.getPagadorRepresentanteLegal()))),
                        fila("Documento", esc(r.getPagadorTipoDocumento()) + " " + esc(r.getPagadorNumeroDocumento())),
                        fila("Correo", enlaceCorreo(r.getPagadorCorreo())),
                        fila("Teléfono", esc(vacioComoGuion(r.getPagadorTelefono())))
                ) +
                seccion("Transacción") +
                tabla(
                        fila("Servicio adquirido", esc(vacioComoGuion(r.getServicioAdquirido()))),
                        fila("Número de factura", esc(vacioComoGuion(r.getNumeroFactura())))
                ) +
                (hayTercero
                        ? seccion("Pago a tercero autorizado") + tabla(
                                fila("Nombre", esc(r.getTerceroNombre())),
                                fila("Representante legal", esc(vacioComoGuion(r.getTerceroRepresentanteLegal()))),
                                fila("Identificación", esc(vacioComoGuion(r.getTerceroTipoDocumento())) + " " + esc(vacioComoGuion(r.getTerceroNumeroDocumento()))))
                        : "") +
                seccion("Cuenta para la transferencia") +
                tabla(
                        fila("Titular", esc(r.getTitularNombre()) + "<br/><span style=\"color:" + GRIS_SUAVE + ";\">" + esc(r.getTitularTipoDocumento()) + " " + esc(r.getTitularNumeroDocumento()) + "</span>"),
                        fila("Banco", esc(r.getBanco())),
                        fila("Cuenta", esc(r.getTipoCuenta()) + " " + esc(enmascararCuenta(r.getNumeroCuenta())))
                ) +
                seccion("Documentos (" + r.getAdjuntos().size() + ")") +
                "<div style=\"font-size:14px;color:" + GRIS_TEXTO + ";margin-bottom:8px;\">" + adjuntos + "</div>" +
                nota("Por seguridad, el número de cuenta completo y los documentos solo se consultan en el panel SIAU.") +
                (esUrlPublica(urlPublica)
                        ? "<div style=\"text-align:center;margin:20px 0 4px;\">" + boton("Abrir en el panel SIAU", urlPublica + "/gestion") + "</div>"
                        : "");
        return layout("Nueva solicitud de reintegro", cuerpo, urlPublica);
    }

    /** Aviso al SIAU de una nueva encuesta de satisfacción (textos de las preguntas tal como están en el formato). */
    public static String notificacionEncuesta(EncuestaSatisfaccion e, String urlPublica) {
        String cuerpo =
                "<div style=\"background:#EFF6FF;border:1px solid " + AZUL + ";border-left:5px solid " + AZUL + ";border-radius:10px;padding:16px 18px;margin:0 0 22px;\">" +
                "<div style=\"font-size:12px;color:" + GRIS_SUAVE + ";text-transform:uppercase;letter-spacing:.5px;font-weight:600;\">Nueva encuesta de satisfacción</div>" +
                "<div style=\"font-size:22px;font-weight:700;color:" + NEGRO + ";margin:4px 0 8px;\">" + esc(e.getPacienteNombre()) + "</div>" +
                "<div style=\"font-size:13.5px;color:" + NEGRO + ";\">Diligenciada el " + e.getFechaRegistro().format(FECHA) + "</div></div>" +
                seccion("Datos del paciente") +
                tabla(
                        fila("Nombre", "<b>" + esc(e.getPacienteNombre()) + "</b>"),
                        fila("Documento", esc(vacioComoGuion(e.getTipoDocumento())) + " " + esc(e.getDocumento())),
                        fila("Teléfono", esc(e.getTelefono()))
                ) +
                seccion("Información de la atención") +
                tabla(
                        fila("Entidad", esc(e.getEntidad())),
                        fila("Sede", esc(e.getSede())),
                        fila("Servicio", esc(e.getServicio())),
                        fila("Profesional", esc(e.getProfesional()))
                ) +
                seccion("Calificación") +
                tabla(
                        filaPregunta("¿ Como califica la atención recibida por parte del personal asistencial?", e.getAtencionAsistencial()),
                        filaPregunta("¿ Como califica la atención recibida por parte del personal asistencial?", e.getAtencionAsistencial2()),
                        filaPregunta("¿Cómo califica los canales que tiene Clinical House para acceder a los servicios de consulta medica de consulta externa, domiciliaria, prioritaria, telexperticia?", e.getCanales()),
                        filaPregunta("¿Cómo califica su experiencia global respecto a los servicios de salud que ha recibido a través de Clinical House, teniendo en cuenta el trato y la calidad del servicio recibido por el personal que lo atendió?", e.getExperienciaGlobal()),
                        filaPregunta("¿Según su experiencia de atención, recomendaría los servicios de Clinical House a sus familiares y amigos?", e.getRecomendaria())
                ) +
                seccion("¿Qué servicio le gustaría que mejoremos? ¿Por qué ?") +
                "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;margin-bottom:20px;\">" + esc(e.getServicioMejorar()) + "</div>" +
                seccion("¿Qué espera encontrar y que más le gusta de la IPS CLINICAL HOUSE?") +
                "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;margin-bottom:20px;\">" + esc(vacioComoGuion(e.getExpectativas())) + "</div>" +
                (esUrlPublica(urlPublica)
                        ? "<div style=\"text-align:center;margin:20px 0 4px;\">" + boton("Ver resultados en el panel SIAU", urlPublica + "/gestion") + "</div>"
                        : "");
        return layout("Nueva encuesta de satisfacción", cuerpo, urlPublica);
    }

    /** Fila de una pregunta de calificación: la respuesta en una píldora con el color del semáforo. */
    private static String filaPregunta(String pregunta, String respuesta) {
        return "<tr><td style=\"padding:10px 12px 10px 0;border-bottom:1px solid " + GRIS_BORDE + ";color:" + GRIS_TEXTO + ";font-size:13.5px;line-height:1.5;vertical-align:top;\">" + esc(pregunta) + "</td>" +
                "<td style=\"padding:10px 0;border-bottom:1px solid " + GRIS_BORDE + ";width:34%;vertical-align:top;text-align:right;\">" + pillSemaforo(respuesta) + "</td></tr>";
    }

    /** Respuesta con el color del semáforo de la encuesta (de mejor a peor). */
    private static String pillSemaforo(String respuesta) {
        if (respuesta == null || respuesta.isBlank()) return "<span style=\"color:" + GRIS_SUAVE + ";\">Sin respuesta</span>";
        String color = switch (respuesta.toLowerCase()) {
            case "muy bueno", "muy buena", "definitivamente si" -> "#0DAD49";
            case "bueno", "buena", "probablemente si" -> "#7BC01E";
            case "regular", "por mejorar" -> "#F9C21C";
            case "mala", "probablemente no" -> "#F97D17";
            case "muy mala", "definitivamente no" -> "#F43046";
            default -> AZUL;
        };
        String texto = "#F9C21C".equals(color) ? "#4A3500" : "#FFFFFF";
        return "<span style=\"display:inline-block;background:" + color + ";color:" + texto + ";font-size:12.5px;font-weight:700;padding:4px 12px;border-radius:999px;white-space:nowrap;\">"
                + esc(capitalizar(respuesta)) + "</span>";
    }

    /** Aviso al solicitante cuando cambia el estado del reintegro. */
    public static String cambioEstadoReintegro(Reintegro r, String estadoAnterior, String nuevoEstado, String observacion, String urlPublica) {
        String cuerpo =
                parrafo("Apreciado(a) <b>" + esc(r.getPagadorNombre()) + "</b>, su solicitud de reintegro <b>" + esc(r.getConsecutivo()) + "</b> tiene una actualización:") +
                tabla(
                        fila("Estado anterior", esc(capitalizar(estadoAnterior))),
                        fila("Nuevo estado", pill(capitalizar(nuevoEstado)))
                ) +
                (observacion != null && !observacion.isBlank()
                        ? seccion("Observación") + "<div style=\"background:" + GRIS_FONDO + ";border-radius:8px;padding:14px;font-size:14px;line-height:1.6;color:" + NEGRO + ";white-space:pre-wrap;\">" + esc(observacion) + "</div>"
                        : "");
        return layout("Actualización de su solicitud de reintegro", cuerpo, urlPublica);
    }

    public static String etiquetaDocumentoReintegro(String tipo) {
        if (tipo == null) return "Documento";
        return switch (tipo) {
            case "CEDULA" -> "Cédula de ciudadanía";
            case "RUT" -> "RUT";
            case "SOPORTE_PAGO" -> "Soporte de pago";
            case "PODER" -> "Poder";
            case "CERTIFICACION_BANCARIA" -> "Certificación bancaria";
            default -> tipo;
        };
    }

    /** "1234567890" → "•••• 7890". */
    private static String enmascararCuenta(String cuenta) {
        if (cuenta == null || cuenta.length() <= 4) return cuenta == null ? "" : cuenta;
        return "•••• " + cuenta.substring(cuenta.length() - 4);
    }

    private static String vacioComoGuion(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }

    // =====================================================================
    // BLOQUES REUTILIZABLES
    // =====================================================================
    /** Content-ID del logo que EmailServiceImpl adjunta en línea (se ve aunque el servidor no sea público). */
    public static final String CID_LOGO = "logoClinicalHouse";

    // =====================================================================
    // FIRMA: la institucional en los correos automáticos; la del funcionario en sus respuestas (mail/Firma.java)
    // =====================================================================
    private static String firma(Firma f) {
        return "<div style=\"margin-top:26px;padding-top:18px;border-top:1px solid " + GRIS_BORDE + ";\">" +
                "<div style=\"font-size:14px;color:" + GRIS_TEXTO + ";margin-bottom:10px;\">Cordialmente,</div>" +
                "<div style=\"font-size:15px;font-weight:700;color:" + NEGRO + ";\">" + esc(f.nombre()) + "</div>" +
                "<div style=\"font-size:13px;color:" + GRIS_TEXTO + ";line-height:1.5;margin:2px 0 8px;\">" + esc(f.cargo()) + "</div>" +
                "<div style=\"font-size:12.5px;color:" + GRIS_SUAVE + ";line-height:1.6;\">" + esc(f.direccion()) + "<br/>" + esc(f.telefono()) + "</div>" +
                "<div style=\"font-size:13px;font-style:italic;font-weight:600;color:" + AZUL + ";margin-top:8px;\">" + esc(Firma.LEMA) + "</div>" +
                "</div>";
    }

    private static String layout(String titulo, String cuerpo, String urlPublica) {
        return layout(titulo, cuerpo, urlPublica, Firma.INSTITUCIONAL);
    }

    private static String layout(String titulo, String cuerpo, String urlPublica, Firma f) {
        String logo = "<img src=\"cid:" + CID_LOGO + "\" alt=\"IPS Clinical House\" height=\"44\" style=\"display:block;height:44px;border:0;\"/>";
        return "<!DOCTYPE html><html lang=\"es\"><body style=\"margin:0;padding:24px 12px;background:" + GRIS_FONDO + ";font-family:'Segoe UI',Arial,sans-serif;\">" +
                "<div style=\"max-width:620px;margin:0 auto;background:#ffffff;border:1px solid " + GRIS_BORDE + ";border-radius:14px;overflow:hidden;\">" +
                "<div style=\"padding:20px 28px;border-bottom:1px solid " + GRIS_BORDE + ";\">" + logo + "</div>" +
                "<div style=\"height:3px;background:" + AZUL + ";\"></div>" +
                "<div style=\"padding:28px;\">" +
                "<h1 style=\"margin:0 0 18px;font-size:20px;font-weight:700;color:" + NEGRO + ";\">" + esc(titulo) + "</h1>" +
                cuerpo +
                firma(f == null ? Firma.INSTITUCIONAL : f) +
                "</div></div></body></html>";
    }

    private static String parrafo(String html) {
        return "<p style=\"margin:0 0 14px;font-size:14.5px;line-height:1.6;color:" + GRIS_TEXTO + ";\">" + html + "</p>";
    }

    private static String nota(String html) {
        return "<p style=\"margin:14px 0 0;font-size:12.5px;line-height:1.5;color:" + GRIS_SUAVE + ";\">" + html + "</p>";
    }

    private static String seccion(String titulo) {
        return "<div style=\"font-size:12px;font-weight:600;color:" + GRIS_SUAVE + ";text-transform:uppercase;letter-spacing:.5px;margin:0 0 8px;\">" + esc(titulo) + "</div>";
    }

    private static String destacado(String etiqueta, String valor, String sub) {
        return "<div style=\"border:1px solid " + GRIS_BORDE + ";border-radius:12px;padding:18px;margin:18px 0;text-align:center;\">" +
                "<div style=\"font-size:12px;color:" + GRIS_SUAVE + ";text-transform:uppercase;letter-spacing:.5px;\">" + esc(etiqueta) + "</div>" +
                "<div style=\"font-size:26px;font-weight:700;color:" + AZUL + ";margin:6px 0;letter-spacing:.5px;\">" + esc(valor) + "</div>" +
                "<div style=\"font-size:13px;color:" + GRIS_SUAVE + ";\">" + esc(sub) + "</div></div>";
    }

    private static String tabla(String... filas) {
        return "<table role=\"presentation\" style=\"width:100%;border-collapse:collapse;margin:0 0 18px;font-size:14px;\">" + String.join("", filas) + "</table>";
    }

    private static String fila(String etiqueta, String valorHtml) {
        return "<tr><td style=\"padding:9px 0;border-bottom:1px solid " + GRIS_BORDE + ";color:" + GRIS_SUAVE + ";width:42%;vertical-align:top;\">" + esc(etiqueta) + "</td>" +
                "<td style=\"padding:9px 0;border-bottom:1px solid " + GRIS_BORDE + ";color:" + NEGRO + ";\">" + valorHtml + "</td></tr>";
    }

    private static String pill(String texto) {
        return "<span style=\"display:inline-block;background:#EAF2FE;color:" + AZUL + ";font-size:12.5px;font-weight:600;padding:2px 10px;border-radius:999px;\">" + esc(texto) + "</span>";
    }

    private static boolean esUrlPublica(String url) {
        if (url == null || url.isBlank()) return false;
        String u = url.toLowerCase();
        return !(u.contains("localhost") || u.contains("127.0.0.1") || u.contains("0.0.0.0") || u.contains("192.168.") || u.contains("10.0."));
    }

    private static String boton(String texto, String url) {
        return "<a href=\"" + url + "\" style=\"display:inline-block;background:" + AZUL + ";color:#ffffff;text-decoration:none;font-size:14px;font-weight:600;padding:11px 20px;border-radius:8px;\">" + esc(texto) + "</a>";
    }

    // =====================================================================
    // UTILIDADES
    // =====================================================================
    public static String esc(String s) {
        return s == null ? "" : HtmlUtils.htmlEscape(s, "UTF-8");
    }

    private static String nombrePaciente(Pqrsf p) {
        return p.getPacPrimerNombre() + " " + (p.getPacSegundoNombre() != null ? p.getPacSegundoNombre() + " " : "")
                + p.getPacPrimerApellido() + " " + (p.getPacSegundoApellido() != null ? p.getPacSegundoApellido() : "");
    }

    private static String nombreFamiliar(Pqrsf p) {
        return (p.getFamPrimerNombre() + " " + (p.getFamSegundoNombre() != null && !p.getFamSegundoNombre().isBlank() ? p.getFamSegundoNombre() + " " : "")
                + p.getFamPrimerApellido() + " " + (p.getFamSegundoApellido() != null ? p.getFamSegundoApellido() : "")).trim();
    }

    /** "(Q) Queja" → "Queja". */
    private static String tipoLimpio(String tipo) {
        return tipo == null ? "solicitud" : tipo.replaceFirst("^\\([A-Z]\\)\\s*", "");
    }

    private static String resumir(String texto, int max) {
        String t = texto == null ? "" : texto.trim();
        return t.length() > max ? t.substring(0, max) + "…" : t;
    }

    private static String enlaceCorreo(String correo) {
        if (correo == null || correo.isBlank()) return "—";
        return "<a href=\"mailto:" + esc(correo) + "\" style=\"color:" + AZUL + ";text-decoration:none;\">" + esc(correo) + "</a>";
    }

    /** Versión en texto plano (algunos clientes y filtros anti-spam la requieren). */
    public static String aTextoPlano(String html) {
        if (html == null) return "";
        String t = html.replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</(p|div|tr|li|h1|h2|ol|ul|table)>", "\n")
                .replaceAll("(?i)<li[^>]*>", "• ")
                .replaceAll("(?i)</td>", "  ")
                .replaceAll("<[^>]+>", "")
                .replace("&middot;", "·").replace("&nbsp;", " ");
        t = HtmlUtils.htmlUnescape(t);
        return t.replaceAll("[ \\t]+\\n", "\n").replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static String descripcionMedio(Pqrsf p) {
        String medio = p.getMedioRespuesta() == null ? "C" : p.getMedioRespuesta();
        return switch (medio) {
            case "A" -> "Domicilio: " + p.getRespDireccion() + ", " + p.getRespBarrio() + ", " + p.getRespMunicipio();
            case "B" -> "Teléfono: " + p.getRespCelular() + (p.getRespTelefonoFijo() != null && !p.getRespTelefonoFijo().isBlank() ? " / " + p.getRespTelefonoFijo() : "");
            default -> "Correo electrónico: " + (p.getRespCorreo() != null ? p.getRespCorreo() : p.getFamEmail());
        };
    }

    private static String capitalizar(String s) {
        if (s == null || s.isBlank()) return "N/A";
        String t = s.replace('_', ' ').trim();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }
}
