package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.correo.CorreoEntrante.Anexo;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Correo que un funcionario sacó de Gmail y sube o pega en el panel: «Descargar mensaje» (.eml), «Imprimir» guardado como PDF,
 * «Mostrar original» o el texto copiado. También acepta solo los documentos (el formato escaneado, una carta, una foto).
 */
final class CorreoExportado {

    private static final Pattern DE = Pattern.compile("^(.{0,120}?)\\s*[<(\\[]\\s*([\\w.+-]+@[\\w.-]+\\.\\w{2,})\\s*[>)\\]](.*)$");
    private static final Pattern CORREO = Pattern.compile("[\\w.+-]+@[\\w.-]+\\.\\w{2,}");
    private static final Pattern ENCABEZADO = Pattern.compile("(?i)^\\*?(de|from|asunto|subject|para|to|cc|cco|enviado(?: el)?|fecha|date|sent)\\s*:\\*?\\s*(.*)$");
    private static final Pattern MENSAJES = Pattern.compile("(?i)^\\d+ (mensajes?|messages?)$");
    private static final Pattern PIE = Pattern.compile("(?i)^(https?://mail\\.google\\.com/.*|\\d{1,2}/\\d{1,2}/\\d{2,4},? .*(gmail|correo).*|\\d+/\\d+)$");

    private CorreoExportado() {}

    static CorreoEntrante abrir(List<MultipartFile> archivos, String texto) throws IOException {
        List<MultipartFile> lista = archivos == null ? List.of() : archivos.stream().filter(a -> a != null && !a.isEmpty()).toList();
        String pegado = texto == null ? "" : texto.replace("\r", "").trim();
        if (lista.isEmpty() && pegado.isEmpty()) throw new IllegalArgumentException("Suba el correo o pegue su texto.");

        String huella = huella(lista, pegado);
        CorreoEntrante correo = null;
        List<Anexo> anexos = new ArrayList<>();
        for (MultipartFile a : lista) {
            String nombre = a.getOriginalFilename() == null ? "archivo" : a.getOriginalFilename().replaceAll(".*[/\\\\]", "").replaceAll("\\p{Cntrl}", "");
            if (nombre.toLowerCase().endsWith(".msg")) {
                throw new IllegalArgumentException("Los archivos .msg de Outlook no se pueden abrir. En Gmail use «Descargar mensaje», o guarde el correo como PDF.");
            }
            CorreoEntrante leido = nombre.toLowerCase().endsWith(".eml") ? original(a.getBytes(), huella)
                    : nombre.toLowerCase().endsWith(".pdf") ? impreso(nombre, a.getBytes(), huella) : null;
            if (leido == null) anexos.add(new Anexo(nombre, a.getContentType() == null ? "application/octet-stream" : a.getContentType(), a.getBytes()));
            else if (correo != null) throw new IllegalArgumentException("Suba un solo correo a la vez.");
            else correo = leido;
        }
        if (correo == null) {
            correo = Pattern.compile("(?im)^message-id:").matcher(pegado).find() && Pattern.compile("(?im)^(mime-version|content-type):").matcher(pegado).find()
                    ? original(pegado.getBytes(StandardCharsets.UTF_8), huella) : pegado(pegado, huella);
        }
        anexos.addAll(0, correo.anexos());
        // Contestarle a una cuenta automática no sirve de nada: queda como un correo sin remitente
        return new CorreoEntrante(correo.mensajeId(), correo.automatico() ? "" : correo.remitente(), correo.nombreRemitente(), correo.asunto(), correo.recibidoEl(),
                correo.referencias(), false, correo.texto(), anexos, correo.anexosGrandes());
    }

    private static CorreoEntrante original(byte[] contenido, String huella) throws IOException {
        try {
            MimeMessage m = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(contenido));
            CorreoEntrante c = CorreoEntrante.leer(m, huella);
            if (c.remitente().isEmpty() && c.asunto().isEmpty() && c.texto().isBlank() && c.anexos().isEmpty()) {
                throw new IllegalArgumentException("Ese archivo no parece un correo de Gmail.");
            }
            return c;
        } catch (MessagingException e) {
            throw new IllegalArgumentException("Ese archivo de correo está dañado y no se pudo abrir.");
        }
    }

    /** «Imprimir» de Gmail guardado como PDF. Null si el PDF es otra cosa (una carta, el formato…). */
    private static CorreoEntrante impreso(String nombre, byte[] contenido, String huella) {
        LectorAnexos.Contenido c;
        try {
            c = LectorAnexos.abrir(nombre, contenido);
        } catch (Exception | StackOverflowError e) {
            return null; // se trata como un adjunto, y ahí se avisa que no se pudo leer
        }
        return c.escaneado() ? null : deImpresion(RadicacionCorreoService.comoTexto(c.palabras()), huella);
    }

    static CorreoEntrante deImpresion(String texto, String huella) {
        List<String> lineas = new ArrayList<>(texto.lines().map(String::trim).filter(l -> !l.isEmpty()).toList());
        int cuenta = -1;
        for (int i = 0; i < Math.min(lineas.size(), 15); i++) if (MENSAJES.matcher(lineas.get(i)).matches()) cuenta = i;
        if (cuenta < 1) return null;
        int de = -1;
        for (int i = cuenta + 1; i < Math.min(lineas.size(), cuenta + 5) && de < 0; i++) if (DE.matcher(lineas.get(i)).matches()) de = i;
        if (de < 0) return null;
        Matcher m = DE.matcher(lineas.get(de));
        m.matches();
        // El asunto va entre la cuenta de quien imprime y «1 mensaje», y puede ocupar varias líneas
        StringBuilder asunto = new StringBuilder();
        for (int i = cuenta - 1; i >= 0 && !CORREO.matcher(lineas.get(i)).find() && !lineas.get(i).equalsIgnoreCase("gmail"); i--) asunto.insert(0, lineas.get(i) + " ");
        int inicio = de + 1;
        while (inicio < lineas.size() && inicio < de + 6 && (ENCABEZADO.matcher(lineas.get(inicio)).matches() || esFecha(lineas.get(inicio)))) inicio++;
        StringBuilder cuerpo = new StringBuilder();
        for (String l : lineas.subList(inicio, lineas.size())) {
            if (l.matches("(?i)^\\d+ (archivos? adjuntos?|adjuntos?|attachments?)$")) break;
            if (!PIE.matcher(l).matches()) cuerpo.append(l).append('\n');
        }
        String nombre = m.group(1).replace("\"", "").trim();
        return new CorreoEntrante(huella, m.group(2).toLowerCase(), nombre.isEmpty() ? null : nombre, asunto.toString().trim(), ahora(),
                List.of(), false, CorreoEntrante.sinCitas(cuerpo.toString()), List.of(), List.of());
    }

    private static boolean esFecha(String l) {
        return l.length() < 60 && l.matches("(?i).*\\d{4}.*\\d{1,2}:\\d{2}.*");
    }

    /** Texto copiado del correo, con o sin sus líneas «De:», «Asunto:»… */
    private static CorreoEntrante pegado(String texto, String huella) {
        CorreoEntrante impreso = deImpresion(texto, huella);
        if (impreso != null) return impreso;
        String remitente = "";
        String nombre = null;
        String asunto = "";
        String[] lineas = texto.split("\n");
        int i = 0;
        for (; i < lineas.length; i++) {
            String l = lineas[i].trim();
            if (l.isEmpty()) continue;
            Matcher e = ENCABEZADO.matcher(l);
            Matcher de = DE.matcher(l);
            if (e.matches()) {
                String clave = e.group(1).toLowerCase();
                String valor = e.group(2).trim();
                if (clave.equals("asunto") || clave.equals("subject")) asunto = valor;
                else if (clave.equals("de") || clave.equals("from")) {
                    Matcher c = CORREO.matcher(valor);
                    if (c.find()) remitente = c.group().toLowerCase();
                    String quien = valor.replaceAll("[<(\\[]?[\\w.+-]+@[\\w.-]+[>)\\]]?", "").replace("\"", "").trim();
                    if (!quien.isEmpty()) nombre = quien;
                }
            } else if (remitente.isEmpty() && i < 6 && de.matches()) { // «Nombre <correo>  10:15 (hace 2 horas)»
                remitente = de.group(2).toLowerCase();
                if (!de.group(1).isBlank()) nombre = de.group(1).replace("\"", "").trim();
            } else if (!l.matches("(?i)^para (mí|mi|m[ií] .*)$")) break;
        }
        String cuerpo = String.join("\n", java.util.Arrays.asList(lineas).subList(i, lineas.length));
        return new CorreoEntrante(huella, remitente, nombre, asunto, ahora(), List.of(), false, CorreoEntrante.sinCitas(cuerpo), List.of(), List.of());
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(ZoneId.of("America/Bogota"));
    }

    /** Identifica lo que se subió cuando el correo no trae su propio número: el mismo archivo no entra dos veces. */
    private static String huella(List<MultipartFile> archivos, String texto) throws IOException {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            for (MultipartFile a : archivos) d.update(a.getBytes());
            d.update(texto.getBytes(StandardCharsets.UTF_8));
            return "subido-" + HexFormat.of().formatHex(d.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
