package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.repository.PqrsfAdjuntoRepository;
import co.clinicalhouse.pqrsf.repository.ReintegroAdjuntoRepository;
import co.clinicalhouse.pqrsf.security.Permiso;
import co.clinicalhouse.pqrsf.security.PermisoService;
import org.springframework.security.core.Authentication;
import co.clinicalhouse.pqrsf.service.FileStorageService;
import org.springframework.http.ContentDisposition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileStorageService fileStorageService;
    private final PqrsfAdjuntoRepository adjuntoRepository;

    /** Orígenes del panel que pueden mostrar los adjuntos dentro de un iframe (visor de PDF). */
    @org.springframework.beans.factory.annotation.Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String origenesPermitidos;

    private final PermisoService permisos;
    private final ReintegroAdjuntoRepository reintegroAdjuntoRepository;
    private final co.clinicalhouse.pqrsf.security.AlcanceSedes sedes;
    private final co.clinicalhouse.pqrsf.repository.SolicitudCorreoRepository solicitudCorreoRepository;

    @Autowired
    private co.clinicalhouse.pqrsf.repository.SalidaRepository salidaRepository;

    @Autowired
    private co.clinicalhouse.pqrsf.repository.TutelaAdjuntoRepository tutelaAdjuntoRepository;

    @Autowired
    public FileController(FileStorageService fileStorageService, PqrsfAdjuntoRepository adjuntoRepository,
                          ReintegroAdjuntoRepository reintegroAdjuntoRepository, PermisoService permisos,
                          co.clinicalhouse.pqrsf.security.AlcanceSedes sedes,
                          co.clinicalhouse.pqrsf.repository.SolicitudCorreoRepository solicitudCorreoRepository) {
        this.solicitudCorreoRepository = solicitudCorreoRepository;
        this.sedes = sedes;
        this.fileStorageService = fileStorageService;
        this.adjuntoRepository = adjuntoRepository;
        this.reintegroAdjuntoRepository = reintegroAdjuntoRepository;
        this.permisos = permisos;
    }

    /**
     * Adjuntos de las solicitudes: solo funcionarios con sesión y permiso para ver los adjuntos
     * del módulo al que pertenece el archivo (PQRSF o Reintegros); descargarlos tiene el suyo.
     */
    @GetMapping("/{nombreArchivo:.+}")
    public ResponseEntity<Resource> descargarArchivo(
            @PathVariable String nombreArchivo,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "false") boolean descargar,
            Authentication auth) {
        if (nombreArchivo.contains("..") || nombreArchivo.contains("/") || nombreArchivo.contains("\\")) {
            throw new IllegalArgumentException("Nombre de archivo inválido.");
        }
        // Solo se sirven archivos que pertenecen a una solicitud registrada
        // …y a una sede que el usuario ve
        var adjuntoPqrsf = adjuntoRepository.findByNombreAlmacenado(nombreArchivo);
        var adjuntoReintegro = adjuntoPqrsf.isPresent() ? java.util.Optional.<co.clinicalhouse.pqrsf.model.ReintegroAdjunto>empty()
                : reintegroAdjuntoRepository.findByNombreAlmacenado(nombreArchivo);
        if (adjuntoPqrsf.isPresent()) {
            Permiso accion = descargar ? Permiso.DESCARGAR_ADJUNTOS_PQRSF : Permiso.ADJUNTOS_PQRSF;
            permisos.exigir(auth, accion);
            sedes.exigir(auth, accion, adjuntoPqrsf.get().getPqrsf().getSede());
        } else if (adjuntoReintegro.isPresent()) {
            Permiso accion = descargar ? Permiso.DESCARGAR_ADJUNTOS_REINTEGROS : Permiso.ADJUNTOS_REINTEGROS;
            permisos.exigir(auth, accion);
            sedes.exigir(auth, accion, adjuntoReintegro.get().getReintegro().getSede());
        } else if (tutelaAdjuntoRepository.findByNombreAlmacenado(nombreArchivo).isPresent()) {
            var tutela = tutelaAdjuntoRepository.findByNombreAlmacenado(nombreArchivo).get().getTutela();
            // En la sala de espera basta con poder verla; radicada, se piden los permisos de los documentos
            Permiso accion = !tutela.radicada() ? Permiso.ESPERA_TUTELAS : descargar ? Permiso.DESCARGAR_ADJUNTOS_TUTELAS : Permiso.ADJUNTOS_TUTELAS;
            permisos.exigir(auth, accion);
            sedes.exigir(auth, accion, tutela.getSede());
        } else if (salidaRepository.findAdjunto(nombreArchivo).isPresent()) {
            Permiso accion = descargar ? Permiso.DESCARGAR_ADJUNTOS_INTERNAS : Permiso.ADJUNTOS_INTERNAS;
            permisos.exigir(auth, accion);
            sedes.exigir(auth, accion, salidaRepository.findAdjunto(nombreArchivo).get().getSalida().getSede());
        } else if (solicitudCorreoRepository.tieneArchivo(nombreArchivo)) {
            // Correos en la sala de espera o rechazados
            permisos.exigirAlguno(auth, Permiso.ESPERA_CORREOS, Permiso.CANCELADAS_CORREOS);
        } else {
            throw new RuntimeException("No se encontró el archivo solicitado.");
        }
        Resource recurso = fileStorageService.cargarComoRecurso(nombreArchivo);

        String contentType = "application/octet-stream";
        try {
            Path path = recurso.getFile().toPath();
            String detectedType = Files.probeContentType(path);
            if (detectedType != null) {
                contentType = detectedType;
            }
        } catch (IOException e) {
            // fallback a octet-stream
        }

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposicion(descargar, nombreOriginal(nombreArchivo)))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "frame-ancestors 'self' " + origenesPermitidos.replace(",", " "))
                .body(recurso);
    }

    /** Nombre con el que el ciudadano subió el archivo (si existe en la base de datos). */
    private String nombreOriginal(String nombreAlmacenado) {
        return adjuntoRepository.findByNombreAlmacenado(nombreAlmacenado)
                .map(a -> a.getNombreOriginal())
                .or(() -> reintegroAdjuntoRepository.findByNombreAlmacenado(nombreAlmacenado).map(a -> a.getNombreOriginal()))
                .or(() -> tutelaAdjuntoRepository.findByNombreAlmacenado(nombreAlmacenado).map(a -> a.getNombreOriginal()))
                .or(() -> salidaRepository.findAdjunto(nombreAlmacenado).map(a -> a.getNombreOriginal()))
                .filter(n -> n != null && !n.isBlank())
                .orElse(nombreAlmacenado);
    }

    private static String disposicion(boolean descargar, String nombre) {
        ContentDisposition.Builder b = descargar ? ContentDisposition.attachment() : ContentDisposition.inline();
        return b.filename(nombre, StandardCharsets.UTF_8).build().toString();
    }
}
