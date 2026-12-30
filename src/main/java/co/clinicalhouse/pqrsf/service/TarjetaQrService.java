package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.model.TarjetaQr;
import co.clinicalhouse.pqrsf.repository.TarjetaQrRepository;
import co.clinicalhouse.pqrsf.security.PermisoService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.Base64;

/** Tarjeta con el QR de la encuesta de satisfacción de servicios: el enlace, los textos y el diseño. La imagen la dibuja el panel. */
@Service
public class TarjetaQrService {

    private final TarjetaQrRepository repository;
    private final PermisoService permisos;
    private final AuditoriaService auditoria;

    public TarjetaQrService(TarjetaQrRepository repository, PermisoService permisos, AuditoriaService auditoria) {
        this.repository = repository;
        this.permisos = permisos;
        this.auditoria = auditoria;
    }

    /** La primera vez crea la tarjeta y le da el módulo nuevo al Jefe SIAU. */
    @Transactional
    public void inicializar() {
        if (repository.existsById(TarjetaQr.UNICA)) return;
        repository.save(new TarjetaQr());
        permisos.otorgarGrupo(PermisoService.JEFE_SIAU, EncuestaServicioService.GRUPO);
    }

    @Transactional(readOnly = true)
    public TarjetaQr obtener() {
        return repository.findById(TarjetaQr.UNICA).orElseGet(TarjetaQr::new);
    }

    /** {@code imagen} null = se conserva la que hay; {@code quitarImagen} vuelve al diseño del sistema. */
    @Transactional
    public TarjetaQr guardar(String enlace, String titulo, String texto, MultipartFile imagen, boolean quitarImagen, boolean ponerQr,
                             double x, double y, double lado, String usuario, String ip, String agente) {
        TarjetaQr t = obtener();
        String antes = t.getEnlace();
        t.setEnlace(enlace(enlace));
        t.setTitulo(corto(titulo, 120));
        t.setTexto(corto(texto, 300));
        if (imagen != null && !imagen.isEmpty()) t.setImagen(dataUrl(imagen));
        else if (quitarImagen) t.setImagen(null);
        t.setPonerQr(ponerQr || t.getImagen() == null);
        if (t.getPonerQr() && t.getEnlace() == null) throw new IllegalArgumentException("Escriba el enlace del formulario: es lo que abre el código QR.");
        t.setQrX(entre(x, 0, 100));
        t.setQrY(entre(y, 0, 100));
        t.setQrLado(entre(lado, 10, 100));
        t.setActualizadoPor(usuario);
        t.setActualizadoEl(LocalDateTime.now());
        repository.save(t);
        auditoria.registrar("ENCUESTA_SERVICIOS", "TARJETA-QR", "EDICION_TARJETA_QR", usuario, ip, agente, new CambiosAuditoria()
                .cambio("Enlace", antes, t.getEnlace()).dato("diseño", t.getImagen() == null ? "Del sistema" : "Propio").json());
        return t;
    }

    private static String enlace(String v) {
        String s = v == null ? "" : v.trim();
        if (s.isEmpty()) return null;
        try {
            URI u = URI.create(s);
            if (s.length() <= 500 && "https".equalsIgnoreCase(u.getScheme()) && u.getHost() != null) return s;
        } catch (IllegalArgumentException e) {
            // no es una dirección: sale el mismo aviso
        }
        throw new IllegalArgumentException("El enlace del formulario debe empezar por https:// (cópielo del botón Enviar de Google Forms).");
    }

    private static String dataUrl(MultipartFile f) {
        if (f.getSize() > ModalService.TAMANO_MAXIMO) throw new IllegalArgumentException("La imagen pesa más de 5 MB. Redúzcala un poco e intente de nuevo.");
        try {
            byte[] b = f.getBytes();
            return "data:" + ModalService.tipoImagen(b) + ";base64," + Base64.getEncoder().encodeToString(b);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer la imagen. Intente de nuevo.");
        }
    }

    private static String corto(String v, int max) {
        String s = v == null ? "" : v.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static double entre(double v, double min, double max) {
        return Double.isNaN(v) ? min : Math.max(min, Math.min(max, v));
    }
}
