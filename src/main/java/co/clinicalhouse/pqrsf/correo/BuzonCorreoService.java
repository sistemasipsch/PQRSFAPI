package co.clinicalhouse.pqrsf.correo;

import co.clinicalhouse.pqrsf.model.BuzonCorreo;
import co.clinicalhouse.pqrsf.repository.BuzonCorreoRepository;
import jakarta.annotation.PostConstruct;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.FetchProfile;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.UIDFolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

/**
 * Revisa el buzón de la jefe SIAU correo por correo. Lo abre en solo lectura: no marca los correos como leídos, no los mueve
 * ni los borra. Empieza por los que lleguen después de activarlo y solo abre los de los remitentes autorizados.
 */
@Service
public class BuzonCorreoService {

    private static final Logger log = LoggerFactory.getLogger(BuzonCorreoService.class);
    private static final int MAX_INTENTOS = 3;

    private final BuzonCorreoRepository repositorio;
    private final RadicacionCorreoService radicacion;

    @Value("${app.correo-entrante.habilitado:false}")
    private boolean habilitado;
    @Value("${app.correo-entrante.protocolo:imaps}")
    private String protocolo;
    @Value("${app.correo-entrante.host:imap.gmail.com}")
    private String host;
    @Value("${app.correo-entrante.puerto:993}")
    private int puerto;
    @Value("${app.correo-entrante.usuario:}")
    private String usuario;
    @Value("${app.correo-entrante.clave:}")
    private String clave;
    /** Correos autorizados, dominios con sus subdominios («@eps.com», «@gov.co») o * para todos. Vacío = ninguno. */
    @Value("${app.correo-entrante.remitentes:}")
    private List<String> remitentes;
    /** Cuenta desde la que escribe el sistema: sus propios avisos también llegan a este buzón. */
    @Value("${app.mail.from:}")
    private String cuentaSistema;

    private boolean activo;
    private String ultimoError = "";
    /** Correo que está fallando y cuántas veces se ha intentado. */
    private long uidConError;
    private int intentos;

    public BuzonCorreoService(BuzonCorreoRepository repositorio, RadicacionCorreoService radicacion) {
        this.repositorio = repositorio;
        this.radicacion = radicacion;
    }

    @PostConstruct
    void iniciar() {
        if (!habilitado) return;
        remitentes = remitentes.stream().map(r -> r.trim().toLowerCase()).filter(r -> !r.isEmpty()).toList();
        // Google muestra la contraseña de aplicación en grupos de cuatro letras separados por espacios
        clave = clave.replaceAll("\\s", "");
        activo = !usuario.isBlank() && !clave.isEmpty() && !remitentes.isEmpty();
        if (activo) {
            log.info("RADICACIÓN POR CORREO activa en {} ({} remitente(s) autorizado(s))", usuario, remitentes.contains("*") ? "todos los" : remitentes.size());
            // En otro hilo: no debe demorar el arranque
            Thread revision = new Thread(() -> {
                String motivo = LectorImagenes.impedimento();
                if (motivo == null) log.info("LECTOR DE FOTOS Y ESCANEADOS OK");
                else log.error("LECTOR DE FOTOS Y ESCANEADOS NO DISPONIBLE: esos adjuntos deberán leerse a mano. En Linux requiere tesseract-ocr-script-latn (ver Dockerfile). Detalle: {}", motivo);
            }, "verificador-lector");
            revision.setDaemon(true);
            revision.start();
        } else log.warn("RADICACIÓN POR CORREO sin iniciar: complete CORREO_ENTRANTE_USUARIO, CORREO_ENTRANTE_CLAVE y CORREO_ENTRANTE_REMITENTES en .env");
    }

    @Scheduled(initialDelayString = "${app.correo-entrante.espera-inicial-segundos:20}",
            fixedDelayString = "${app.correo-entrante.intervalo-segundos:60}", timeUnit = java.util.concurrent.TimeUnit.SECONDS)
    public void revisar() {
        if (!activo) return;
        try {
            revisarBuzon();
            if (!ultimoError.isEmpty()) log.info("El buzón {} volvió a responder.", usuario);
            ultimoError = "";
        } catch (AuthenticationFailedException e) {
            avisar("Gmail rechazó la cuenta " + usuario + ". Use una contraseña de aplicación (https://myaccount.google.com/apppasswords)", e);
        } catch (Exception e) {
            avisar("No se pudo revisar el buzón " + usuario + "; se intenta de nuevo en la próxima revisión", e);
        }
    }

    /** El mismo error se registra una sola vez, no en cada revisión. */
    private void avisar(String mensaje, Exception e) {
        if (!mensaje.equals(ultimoError)) log.error("RADICACIÓN POR CORREO: {}. Detalle: {}", mensaje, e.toString());
        ultimoError = mensaje;
    }

    private synchronized void revisarBuzon() throws MessagingException {
        Properties p = new Properties();
        // Sin límite de espera, un corte de conexión dejaría detenidas también las alertas del semáforo
        for (String t : List.of("connectiontimeout", "timeout", "writetimeout")) p.put("mail." + protocolo + "." + t, "20000");
        // Leer un correo no lo marca como leído
        p.put("mail." + protocolo + ".peek", "true");
        p.put("mail." + protocolo + ".ssl.checkserveridentity", "true");
        try (Store store = Session.getInstance(p).getStore(protocolo)) {
            store.connect(host, puerto, usuario, clave);
            try (Folder bandeja = store.getFolder("INBOX")) {
                bandeja.open(Folder.READ_ONLY);
                revisarBandeja(bandeja, (UIDFolder) bandeja);
            }
        }
    }

    private void revisarBandeja(Folder bandeja, UIDFolder uids) throws MessagingException {
        BuzonCorreo buzon = repositorio.findById(usuario.toLowerCase()).orElse(null);
        if (buzon == null || buzon.getSerieUid() != uids.getUIDValidity()) {
            if (buzon != null) log.warn("El servidor renumeró el buzón {}: se revisan los correos que lleguen desde ahora.", usuario);
            repositorio.save(new BuzonCorreo(usuario.toLowerCase(), uids.getUIDValidity(), ultimoUid(bandeja, uids)));
            return;
        }

        long desde = buzon.getUltimoUid() + 1;
        Message[] nuevos = Arrays.stream(uids.getMessagesByUID(desde, UIDFolder.LASTUID)).filter(m -> m != null).toArray(Message[]::new);
        FetchProfile encabezados = new FetchProfile();
        encabezados.add(FetchProfile.Item.ENVELOPE);
        encabezados.add(UIDFolder.FetchProfileItem.UID);
        bandeja.fetch(nuevos, encabezados);

        record Nuevo(long uid, Message mensaje) {}
        List<Nuevo> enOrden = new java.util.ArrayList<>();
        // Si no hay nuevos, el servidor devuelve el último que ya se revisó
        for (Message m : nuevos) if (uids.getUID(m) >= desde) enOrden.add(new Nuevo(uids.getUID(m), m));
        enOrden.sort(Comparator.comparingLong(Nuevo::uid));
        for (Nuevo n : enOrden) {
            if (!revisarCorreo(n.mensaje(), n.uid(), buzon.getSerieUid())) return; // se reintenta en la próxima revisión
            buzon.setUltimoUid(n.uid());
            buzon = repositorio.save(buzon);
        }
    }

    private static long ultimoUid(Folder bandeja, UIDFolder uids) throws MessagingException {
        int n = bandeja.getMessageCount();
        return n == 0 ? 0 : uids.getUID(bandeja.getMessage(n));
    }

    /** @return false si falló y se debe intentar otra vez. */
    private boolean revisarCorreo(Message m, long uid, long serie) throws MessagingException {
        String remitente = CorreoEntrante.remitenteDe(m);
        // De los no autorizados no se abre ni se guarda nada
        if (!autorizado(remitente)) return true;
        String id = "<" + uid + "." + serie + "@" + usuario.toLowerCase() + ">";
        try {
            radicacion.procesar(CorreoEntrante.leer(m, id));
            return true;
        } catch (MessagingException e) {
            // Conexión perdida: la revisión termina aquí. Si el dañado es el correo, sigue abajo
            if (!m.getFolder().isOpen()) throw e;
            return fallo(id, remitente, uid, e);
        } catch (IOException | RuntimeException e) {
            return fallo(id, remitente, uid, e);
        }
    }

    private boolean fallo(String id, String remitente, long uid, Exception e) {
        intentos = uid == uidConError ? intentos + 1 : 1;
        uidConError = uid;
        log.error("No se pudo radicar el correo n.º {} de {} (intento {}/{})", uid, usuario, intentos, MAX_INTENTOS, e);
        if (intentos < MAX_INTENTOS) return false;
        radicacion.anotarError(id, remitente, LocalDateTime.now(), "Debe radicarse a mano. " + e.getMessage());
        return true;
    }

    private boolean autorizado(String remitente) {
        if (remitente.isEmpty() || remitente.equalsIgnoreCase(cuentaSistema.trim())) return false;
        return remitentes.stream().anyMatch(r -> r.equals("*") || (r.startsWith("@")
                ? remitente.endsWith(r) || remitente.endsWith("." + r.substring(1)) : remitente.equals(r)));
    }
}
