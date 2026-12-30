package co.clinicalhouse.pqrsf.config;

import co.clinicalhouse.pqrsf.security.PermisoService;
import co.clinicalhouse.pqrsf.service.ConfiguracionService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Al arrancar: siembra permisos, áreas y cargos (si están vacíos) y aplica los tiempos de respuesta guardados. */
@Component
public class InicializadorConfiguracion implements ApplicationRunner {

    private final PermisoService permisoService;
    private final ConfiguracionService configuracionService;
    private final co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos;
    private final co.clinicalhouse.pqrsf.service.EncuestaService encuestas;
    private final co.clinicalhouse.pqrsf.service.TipoTutelaService tiposTutela;
    private final co.clinicalhouse.pqrsf.service.TarjetaQrService tarjetaQr;

    public InicializadorConfiguracion(PermisoService permisoService, ConfiguracionService configuracionService,
                                      co.clinicalhouse.pqrsf.service.ConsecutivoService consecutivos,
                                      co.clinicalhouse.pqrsf.service.EncuestaService encuestas,
                                      co.clinicalhouse.pqrsf.service.TipoTutelaService tiposTutela,
                                      co.clinicalhouse.pqrsf.service.TarjetaQrService tarjetaQr) {
        this.tarjetaQr = tarjetaQr;
        this.tiposTutela = tiposTutela;
        this.consecutivos = consecutivos;
        this.encuestas = encuestas;
        this.permisoService = permisoService;
        this.configuracionService = configuracionService;
    }

    @Override
    public void run(ApplicationArguments args) {
        configuracionService.inicializar(); // primero los catálogos (cargos, áreas, sedes)…
        permisoService.inicializar();       // …luego los roles y sus permisos
        consecutivos.ampliarColumnas();
        consecutivos.inicializar();
        encuestas.numerarAnteriores();
        tiposTutela.inicializar();          // después de los permisos: la primera vez le da el módulo al Jefe SIAU
        tarjetaQr.inicializar();            // igual, con la encuesta de satisfacción de servicios
    }
}
