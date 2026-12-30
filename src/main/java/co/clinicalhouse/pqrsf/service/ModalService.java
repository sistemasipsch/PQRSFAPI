package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.ModalResponseDTO;
import co.clinicalhouse.pqrsf.model.ModalFormulario;
import co.clinicalhouse.pqrsf.model.ModalImagen;
import co.clinicalhouse.pqrsf.repository.ModalFormularioRepository;
import co.clinicalhouse.pqrsf.repository.ModalImagenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Módulo de modales: imágenes informativas que se muestran al abrir un formulario público.
 * <ul>
 *   <li>La imagen se guarda en la base en base64, tal cual se subió (sin pérdida de calidad).</li>
 *   <li>Inhabilitar = borrado lógico (queda guardado para volver a habilitarlo).</li>
 *   <li>Eliminar = borrado físico: solo para modales inhabilitados; la imagen se borra en cascada.</li>
 *   <li>Un modal es general (todas las sedes) o de una sede. Habilitarlo inhabilita el que estuviera habilitado en el mismo
 *       formulario y la misma sede.</li>
 * </ul>
 * Todas las acciones quedan en la auditoría (entidad MODAL).
 */
@Service
public class ModalService {

    /** Tamaño máximo de la imagen: suficiente para buena calidad sin hacer lento el formulario. */
    public static final long TAMANO_MAXIMO = 5L * 1024 * 1024;
    public static final int ANCHO_MINIMO = 30;
    public static final int ANCHO_MAXIMO = 100;

    private final ModalFormularioRepository repository;
    private final ModalImagenRepository imagenRepository;
    private final AuditoriaService auditoria;
    private final ConfiguracionService configuracion;

    public ModalService(ModalFormularioRepository repository, ModalImagenRepository imagenRepository,
                        AuditoriaService auditoria, ConfiguracionService configuracion) {
        this.configuracion = configuracion;
        this.repository = repository;
        this.imagenRepository = imagenRepository;
        this.auditoria = auditoria;
    }

    // =====================================================================
    // FORMULARIO PÚBLICO
    // =====================================================================

    /** Modal habilitado de un formulario, con su imagen lista para mostrar (data URL). {@code sede} null = el general. */
    @Transactional(readOnly = true)
    public Optional<Map<String, Object>> publicoDe(String formulario, String sede) {
        String f = formulario(formulario);
        Optional<ModalFormulario> habilitado = StringUtils.hasText(sede)
                ? repository.findFirstByFormularioAndSedeIgnoreCaseAndActivoTrueOrderByFechaActualizacionDesc(f, sede.trim())
                : repository.findFirstByFormularioAndSedeIsNullAndActivoTrueOrderByFechaActualizacionDesc(f);
        return habilitado.flatMap(m ->
                imagenRepository.findById(m.getId()).map(img -> {
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put("id", m.getId());
                    r.put("titulo", m.getTitulo());
                    r.put("anchoPorcentaje", m.getAnchoPorcentaje());
                    r.put("imagen", dataUrl(m, img));
                    return r;
                }));
    }

    // =====================================================================
    // PANEL
    // =====================================================================

    @Transactional(readOnly = true)
    public List<ModalResponseDTO> listar(java.util.Set<String> alcance) {
        return repository.findAllByOrderByFormularioAscActivoDescFechaActualizacionDesc().stream()
                .filter(m -> co.clinicalhouse.pqrsf.security.AlcanceSedes.visible(alcance, m.getSede())).map(ModalResponseDTO::de).toList();
    }

    /** Sede del modal; null si es general. */
    @Transactional(readOnly = true)
    public String sedeDe(Long id) {
        return buscar(id).getSede();
    }

    @Transactional(readOnly = true)
    public String imagen(Long id) {
        ModalFormulario m = buscar(id);
        return imagenRepository.findById(id).map(img -> dataUrl(m, img))
                .orElseThrow(() -> new IllegalArgumentException("El modal no tiene imagen."));
    }

    @Transactional
    public ModalResponseDTO crear(MultipartFile archivo, String titulo, String formulario, String sede, Integer anchoPorcentaje,
                                  boolean activar, String usuario, String ip, String agente) {
        if (archivo == null || archivo.isEmpty()) {
            throw new IllegalArgumentException("Seleccione la imagen del modal.");
        }
        if (archivo.getSize() > TAMANO_MAXIMO) {
            throw new IllegalArgumentException("La imagen pesa más de 5 MB. Redúzcala un poco e intente de nuevo.");
        }
        byte[] bytes;
        try {
            bytes = archivo.getBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer la imagen. Intente de nuevo.");
        }
        String mime = tipoImagen(bytes);

        ModalFormulario m = new ModalFormulario();
        m.setTitulo(titulo(titulo));
        m.setFormulario(formulario(formulario));
        m.setSede(configuracion.validarSede(sede));
        m.setAnchoPorcentaje(ancho(anchoPorcentaje));
        m.setActivo(false);
        m.setNombreArchivo(nombreArchivo(archivo.getOriginalFilename()));
        m.setTipoMime(mime);
        m.setTamanoBytes((long) bytes.length);
        m.setCreadoPor(usuario);
        m.setActualizadoPor(usuario);
        m = repository.save(m);
        imagenRepository.save(new ModalImagen(m, Base64.getEncoder().encodeToString(bytes)));

        auditoria.registrar("MODAL", codigo(m), "CREACION_MODAL", usuario, ip, agente, detalle(m));
        if (activar) habilitar(m, usuario, ip, agente);
        return ModalResponseDTO.de(m);
    }

    @Transactional
    public ModalResponseDTO editar(Long id, String titulo, String formulario, String sede, Integer anchoPorcentaje,
                                   String usuario, String ip, String agente) {
        ModalFormulario m = buscar(id);
        String formularioAnterior = m.getFormulario();
        String antesTitulo = m.getTitulo();
        Integer antesAncho = m.getAnchoPorcentaje();
        m.setTitulo(titulo(titulo));
        m.setFormulario(formulario(formulario));
        String antesSede = m.getSede();
        if (sede == null || !sede.trim().equalsIgnoreCase(antesSede)) m.setSede(configuracion.validarSede(sede));
        m.setAnchoPorcentaje(ancho(anchoPorcentaje));
        tocar(m, usuario);
        repository.save(m);
        auditoria.registrar("MODAL", codigo(m), "EDICION_MODAL", usuario, ip, agente, new CambiosAuditoria()
                .dato("titulo", m.getTitulo())
                .cambio("Nombre", antesTitulo, m.getTitulo())
                .cambio("Formulario", formularioAnterior, m.getFormulario())
                .cambio("Sede", nombreSede(antesSede), nombreSede(m.getSede()))
                .cambio("Tamaño en pantalla", antesAncho + "%", m.getAnchoPorcentaje() + "%")
                .json());
        // Si pasó a otro formulario o sede estando habilitado, allá no pueden quedar dos
        if (Boolean.TRUE.equals(m.getActivo()) && !(m.getFormulario().equals(formularioAnterior) && java.util.Objects.equals(m.getSede(), antesSede))) {
            inhabilitarOtros(m, usuario, ip, agente);
        }
        return ModalResponseDTO.de(m);
    }

    @Transactional
    public ModalResponseDTO cambiarEstado(Long id, boolean activo, String usuario, String ip, String agente) {
        ModalFormulario m = buscar(id);
        if (activo) {
            habilitar(m, usuario, ip, agente);
        } else if (Boolean.TRUE.equals(m.getActivo())) {
            m.setActivo(false);
            tocar(m, usuario);
            repository.save(m);
            auditoria.registrar("MODAL", codigo(m), "INHABILITACION_MODAL", usuario, ip, agente, detalle(m));
        }
        return ModalResponseDTO.de(m);
    }

    /** Borrado definitivo (físico). Solo se permite sobre modales inhabilitados. */
    @Transactional
    public void eliminar(Long id, String usuario, String ip, String agente) {
        ModalFormulario m = buscar(id);
        if (Boolean.TRUE.equals(m.getActivo())) {
            throw new IllegalArgumentException("Inhabilite el modal antes de eliminarlo definitivamente.");
        }
        String detalle = detalle(m);
        String codigo = codigo(m);
        repository.eliminarDefinitivo(id); // ON DELETE CASCADE borra también la imagen
        auditoria.registrar("MODAL", codigo, "ELIMINACION_MODAL", usuario, ip, agente, detalle);
    }

    // =====================================================================
    // AUXILIARES
    // =====================================================================

    private void habilitar(ModalFormulario m, String usuario, String ip, String agente) {
        if (Boolean.TRUE.equals(m.getActivo())) return;
        inhabilitarOtros(m, usuario, ip, agente);
        m.setActivo(true);
        tocar(m, usuario);
        repository.save(m);
        auditoria.registrar("MODAL", codigo(m), "HABILITACION_MODAL", usuario, ip, agente, detalle(m));
    }

    /** Un formulario muestra un solo modal general y uno por sede: los demás habilitados de esa misma sede se inhabilitan. */
    private void inhabilitarOtros(ModalFormulario m, String usuario, String ip, String agente) {
        for (ModalFormulario otro : repository.findByFormularioAndActivoTrue(m.getFormulario())) {
            if (otro.getId().equals(m.getId()) || !java.util.Objects.equals(otro.getSede(), m.getSede())) continue;
            otro.setActivo(false);
            tocar(otro, usuario);
            repository.save(otro);
            auditoria.registrar("MODAL", codigo(otro), "INHABILITACION_MODAL", usuario, ip, agente,
                    detalle(otro).replaceFirst("\\}$", ",\"motivo\":\"Reemplazado por " + codigo(m) + "\"}"));
        }
    }

    private ModalFormulario buscar(Long id) {
        return repository.findById(id).orElseThrow(() -> new IllegalArgumentException("El modal no existe."));
    }

    private static void tocar(ModalFormulario m, String usuario) {
        m.setActualizadoPor(usuario);
        m.setFechaActualizacion(LocalDateTime.now());
    }

    private static String dataUrl(ModalFormulario m, ModalImagen img) {
        return "data:" + m.getTipoMime() + ";base64," + img.getContenidoBase64();
    }

    /** Tipo real de la imagen según sus primeros bytes (no se confía en la extensión del archivo). */
    static String tipoImagen(byte[] b) {
        if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length > 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (b.length > 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "image/gif";
        throw new IllegalArgumentException("El archivo no es una imagen válida. Use PNG, JPG, WEBP o GIF.");
    }

    private static String formulario(String f) {
        String v = f == null ? "" : f.trim().toUpperCase(Locale.ROOT);
        if (!ModalFormulario.FORMULARIOS.contains(v)) {
            throw new IllegalArgumentException("Seleccione el formulario donde se mostrará el modal.");
        }
        return v;
    }

    private static String titulo(String t) {
        if (!StringUtils.hasText(t)) throw new IllegalArgumentException("Escriba un nombre para identificar el modal.");
        String v = t.trim();
        return v.length() > 150 ? v.substring(0, 150) : v;
    }

    private static int ancho(Integer a) {
        if (a == null) return 60;
        return Math.max(ANCHO_MINIMO, Math.min(ANCHO_MAXIMO, a));
    }

    private static String nombreArchivo(String n) {
        if (n == null) return null;
        String v = n.replaceAll("[\\\\/]", "_").trim();
        return v.length() > 200 ? v.substring(v.length() - 200) : v;
    }

    private static String nombreSede(String sede) {
        return sede == null ? "Todas las sedes" : sede;
    }

    private static String codigo(ModalFormulario m) {
        return "MOD-" + m.getId();
    }

    private static String detalle(ModalFormulario m) {
        return String.format("{\"titulo\":\"%s\",\"formulario\":\"%s\",\"sede\":\"%s\",\"ancho\":\"%d%%\",\"activo\":%s,\"archivo\":\"%s\",\"tamanoKB\":%d}",
                json(m.getTitulo()), m.getFormulario(), json(nombreSede(m.getSede())), m.getAnchoPorcentaje(), m.getActivo(),
                json(m.getNombreArchivo()), m.getTamanoBytes() == null ? 0 : m.getTamanoBytes() / 1024);
    }

    private static String json(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "'");
    }
}
