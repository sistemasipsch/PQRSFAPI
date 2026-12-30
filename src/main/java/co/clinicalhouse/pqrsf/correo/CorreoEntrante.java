package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.mail.EmailTemplates;
import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeUtility;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

/** Un correo del buzón con lo que se necesita para radicarlo. */
record CorreoEntrante(String mensajeId, String remitente, String nombreRemitente, String asunto, LocalDateTime recibidoEl,
                      List<String> referencias, boolean automatico, String texto, List<Anexo> anexos, List<String> anexosGrandes) {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");
    private static final int MAX_ANEXO = 20 * 1024 * 1024;
    private static final int MAX_NIVELES = 10;

    /** Archivo adjunto, listo para guardarse igual que los del formulario web. */
    record Anexo(String nombre, String tipo, byte[] contenido) implements MultipartFile {
        @Override public String getName() { return "archivos"; }
        @Override public String getOriginalFilename() { return nombre; }
        @Override public String getContentType() { return tipo; }
        @Override public boolean isEmpty() { return contenido.length == 0; }
        @Override public long getSize() { return contenido.length; }
        @Override public byte[] getBytes() { return contenido; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(contenido); }
        @Override public void transferTo(File destino) throws IOException { Files.write(destino.toPath(), contenido); }
    }

    /** Correo de quien escribe, en minúsculas (vacío si no lo trae). */
    static String remitenteDe(Message m) throws MessagingException {
        Address[] de = m.getFrom();
        return de != null && de.length > 0 && de[0] instanceof InternetAddress a && a.getAddress() != null
                ? a.getAddress().trim().toLowerCase() : "";
    }

    static CorreoEntrante leer(Message m, String idAlterno) throws MessagingException, IOException {
        Contenido c = new Contenido();
        c.recorrer(m, 0);
        String nombre = m.getFrom() != null && m.getFrom().length > 0 && m.getFrom()[0] instanceof InternetAddress a ? a.getPersonal() : null;
        Date recibido = m.getReceivedDate() != null ? m.getReceivedDate() : m.getSentDate();
        String id = primero(m, "Message-ID");
        List<String> referencias = new ArrayList<>();
        Pattern.compile("<[^>]+>").matcher(primero(m, "References") + " " + primero(m, "In-Reply-To")).results()
                .forEach(r -> referencias.add(r.group()));
        return new CorreoEntrante(
                id.isBlank() || id.length() > 300 ? idAlterno : id.trim(),
                remitenteDe(m), nombre, m.getSubject() == null ? "" : m.getSubject().trim(),
                LocalDateTime.ofInstant((recibido == null ? new Date() : recibido).toInstant(), COLOMBIA),
                referencias, esAutomatico(m), sinCitas(c.texto()), c.anexos, c.grandes);
    }

    boolean esRespuesta() {
        return !referencias.isEmpty() && asunto.matches("(?i)^(re|rv|resp?)\\s*:.*");
    }

    /** Respuestas automáticas, boletines, rebotes y cuentas «no responder»: contestarles crearía un ciclo de correos. */
    private static boolean esAutomatico(Message m) throws MessagingException {
        String auto = primero(m, "Auto-Submitted").trim().toLowerCase();
        return (!auto.isEmpty() && !auto.startsWith("no"))
                || primero(m, "Precedence").toLowerCase().matches("\\s*(bulk|list|junk|auto_reply)\\s*")
                || !primero(m, "List-Id").isBlank() || !primero(m, "List-Unsubscribe").isBlank()
                || !primero(m, "X-Autoreply").isBlank()
                || remitenteDe(m).matches("(mailer-daemon|postmaster|no-?_?reply|noresponder|no-responder|donotreply).*");
    }

    private static String primero(Message m, String encabezado) throws MessagingException {
        String[] v = m.getHeader(encabezado);
        return v == null || v.length == 0 || v[0] == null ? "" : v[0];
    }

    /** Solo lo que escribió la persona: sin el mensaje anterior que se copia al responder. Los reenviados se conservan. */
    static String sinCitas(String texto) {
        StringBuilder limpio = new StringBuilder();
        String[] lineas = texto.replace("\r", "").split("\n");
        for (int i = 0; i < lineas.length; i++) {
            String l = lineas[i];
            String conSiguiente = (l + " " + (i + 1 < lineas.length ? lineas[i + 1] : "")).trim();
            if (l.trim().matches("(?i)-+\\s*(mensaje original|original message)\\s*-+")
                    || (l.trim().matches("(?i)^(el|on)\\s.+") && conSiguiente.matches("(?i)^(el|on)\\s.{5,250}(escribió|wrote):.*"))) break;
            if (!l.trim().startsWith(">")) limpio.append(l).append('\n');
        }
        return limpio.toString().replaceAll("\n{3,}", "\n\n").trim();
    }

    /** Separa el mensaje de los archivos adjuntos. */
    private static final class Contenido {
        final StringBuilder plano = new StringBuilder();
        final StringBuilder html = new StringBuilder();
        final List<Anexo> anexos = new ArrayList<>();
        final List<String> grandes = new ArrayList<>();

        String texto() {
            if (!plano.toString().isBlank()) return plano.toString();
            // Sin estilos ni el mensaje anterior que Gmail u Outlook copian al responder
            return EmailTemplates.aTextoPlano(html.toString()
                    .replaceAll("(?is)<(style|script|head)\\b.*?</\\1>", "")
                    .replaceAll("(?is)<blockquote\\b.*", ""));
        }

        void recorrer(Part p, int nivel) throws MessagingException, IOException {
            if (nivel > MAX_NIVELES) return;
            String nombre = p.getFileName();
            if (nombre == null && p.isMimeType("multipart/*") && p.getContent() instanceof Multipart partes) {
                for (int i = 0; i < partes.getCount(); i++) recorrer(partes.getBodyPart(i), nivel + 1);
            } else if (p.isMimeType("message/rfc822") && p.getContent() instanceof Part correoAdjunto) {
                recorrer(correoAdjunto, nivel + 1);
            } else if (nombre == null && !Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition()) && p.isMimeType("text/*")) {
                (p.isMimeType("text/html") ? html : plano).append(p.getContent()).append('\n');
            } else if (nombre != null && !esImagenDelTexto(p)) {
                anexo(p, nombre);
            }
        }

        /** Logos y firmas que van dentro del mensaje: no son anexos. */
        private static boolean esImagenDelTexto(Part p) throws MessagingException {
            return p.isMimeType("image/*") && !Part.ATTACHMENT.equalsIgnoreCase(p.getDisposition()) && p.getHeader("Content-ID") != null;
        }

        private void anexo(Part p, String original) throws MessagingException, IOException {
            String nombre = MimeUtility.decodeText(original).replaceAll("[\\\\/\\p{Cntrl}]", "_").replace("..", ".").trim();
            if (nombre.length() > 200) nombre = nombre.substring(nombre.length() - 200);
            try (InputStream entrada = p.getInputStream()) {
                byte[] contenido = entrada.readNBytes(MAX_ANEXO + 1);
                if (contenido.length > MAX_ANEXO) grandes.add(nombre);
                else if (contenido.length > 0) anexos.add(new Anexo(nombre, p.getContentType().split(";")[0].trim().toLowerCase(), contenido));
            }
        }
    }
}
