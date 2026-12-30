package co.clinicalhouse.pqrsf.controller;

import co.clinicalhouse.pqrsf.dto.NotificacionDTO;
import co.clinicalhouse.pqrsf.security.AlcanceSedes;
import co.clinicalhouse.pqrsf.service.NotificacionesService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Campanilla del panel: cada usuario ve solo lo que permiten su rol y sus sedes. */
@RestController
@RequestMapping("/api/notificaciones")
public class NotificacionesController {

    private final NotificacionesService service;
    private final AlcanceSedes sedes;

    public NotificacionesController(NotificacionesService service, AlcanceSedes sedes) {
        this.service = service;
        this.sedes = sedes;
    }

    @GetMapping
    public ResponseEntity<List<NotificacionDTO>> listar(Authentication auth) {
        return ResponseEntity.ok(service.listar(auth.getName(), permiso -> sedes.de(auth, permiso)));
    }

    /** El usuario abrió la campanilla: todo lo recibido hasta ahora queda leído. */
    @PostMapping("/vistas")
    public ResponseEntity<Void> marcarVistas(Authentication auth) {
        service.marcarVistas(auth.getName());
        return ResponseEntity.noContent().build();
    }
}
