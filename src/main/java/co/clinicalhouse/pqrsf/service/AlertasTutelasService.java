package co.clinicalhouse.pqrsf.service;

import co.clinicalhouse.pqrsf.dto.TutelaResponseDTO;
import co.clinicalhouse.pqrsf.mail.EmailTemplates;
import co.clinicalhouse.pqrsf.model.Tutela;
import co.clinicalhouse.pqrsf.model.TutelaTraza;
import co.clinicalhouse.pqrsf.model.Usuario;
import co.clinicalhouse.pqrsf.repository.TutelaRepository;
import co.clinicalhouse.pqrsf.repository.UsuarioRepository;
import co.clinicalhouse.pqrsf.sla.SlaPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Avisos por correo de las tutelas y requerimientos sin responder, también los que siguen en la sala de espera: por vencer, urgente y
 * vencida, con las mismas horas de las alertas de PQRSF. Como el término lo fija un juez, todos llegan al encargado y al Jefe SIAU.
 */
@Service
public class AlertasTutelasService {

    private static final Logger log = LoggerFactory.getLogger(AlertasTutelasService.class);
    private static final String AUTOR = "SEMAFORO_AUTOMATICO";

    private final TutelaRepository tutelas;
    private final UsuarioRepository usuarios;
    private final EmailService correo;
    private final TransactionTemplate transaccion;

    @Value("${app.alertas.habilitadas:true}")
    private boolean habilitadas;
    @Value("${app.alertas.horas-encargado:10}")
    private long horasAviso;
    @Value("${app.alertas.horas-jefe:7}")
    private long horasUrgente;
    @Value("${app.mail.siau-chief-email:siau@clinicalhouse.co}")
    private String correoJefe;
    @Value("${app.public-url:}")
    private String urlPublica;

    public AlertasTutelasService(TutelaRepository tutelas, UsuarioRepository usuarios, EmailService correo, TransactionTemplate transaccion) {
        this.tutelas = tutelas;
        this.usuarios = usuarios;
        this.correo = correo;
        this.transaccion = transaccion;
    }

    @Scheduled(cron = "${app.alertas.cron:0 */5 * * * *}")
    public void revisar() {
        if (!habilitadas || !correo.correoHabilitado()) return;
        try {
            enviarPendientes();
        } catch (RuntimeException e) {
            log.error("No se pudo completar la revisión de alertas de tutelas", e);
        }
    }

    void enviarPendientes() {
        List<Usuario> activos = usuarios.findByActivoTrueOrderByNombreAsc();
        for (Tutela t : tutelas.findAbiertas()) {
            int aviso = avisoQueToca(TutelaResponseDTO.semaforo(t));
            if (aviso > (t.getAvisoEnviado() == null ? 0 : t.getAvisoEnviado())) avisar(t.getId(), aviso, activos);
        }
    }

    /** 0 = aún no, 1 = por vencer, 2 = urgente, 3 = vencida. En términos muy cortos, desde la mitad y desde el último tercio. */
    int avisoQueToca(SlaPolicy.Evaluacion sla) {
        if (sla.semaforo() == SlaPolicy.Semaforo.FINALIZADO) return 0;
        if (sla.semaforo() == SlaPolicy.Semaforo.ROJO) return 3;
        long plazo = sla.minutosTranscurridos() + sla.minutosRestantes();
        if (sla.minutosRestantes() <= Math.min(horasUrgente * 60, plazo / 3)) return 2;
        return sla.minutosRestantes() <= Math.min(horasAviso * 60, plazo / 2) ? 1 : 0;
    }

    /** Cuenta como enviado si le llegó al menos a una persona; si no salió ninguno, se intenta en la próxima revisión. */
    private void avisar(Long id, int aviso, List<Usuario> activos) {
        transaccion.executeWithoutResult(x -> {
            Tutela t = tutelas.findById(id).orElse(null);
            if (t == null) return;
            TutelaResponseDTO dto = TutelaResponseDTO.de(t, false, List.of());
            Set<String> destinos = new LinkedHashSet<>();
            activos.stream().filter(u -> u.getNombre().equalsIgnoreCase(t.getResponsableAsignado())).forEach(u -> destinos.add(u.getCorreo().toLowerCase()));
            destinos.add(correoJefe.trim().toLowerCase());
            String nombre = t.getConsecutivo() != null ? "La " + t.getConsecutivo() : "Una tutela en la sala de espera";
            String asunto = "[SIAU] URGENTE · " + (aviso == 3 ? nombre + " se venció sin respuesta" : nombre + ": " + dto.tiempoRespuestaTexto().toLowerCase());
            List<String> enviados = destinos.stream().filter(d -> correo.enviarAlertaSemaforo(d, asunto, EmailTemplates.alertaTutela(dto, aviso == 3, urlPublica))).toList();
            if (enviados.isEmpty()) return;
            t.setAvisoEnviado(aviso);
            t.addTraza(new TutelaTraza(t.getEstado(), t.getEstado(), "Alerta automática: " + dto.tiempoRespuestaTexto().toLowerCase()
                    + ". Aviso enviado a " + String.join(", ", enviados) + ".", AUTOR));
            tutelas.save(t);
        });
    }
}
