package co.clinicalhouse.pqrsf.security;

/** Rechazo de acceso al módulo de Usuarios, con un motivo que el frontend interpreta. */
public class AccesoUsuariosException extends RuntimeException {

    public enum Motivo {
        /** La sesión no es de un Super Administrador activo. */
        NO_SUPER_ADMIN,
        /** Coordinador de sede que intenta administrar un usuario o datos fuera de sus sedes o permisos. */
        FUERA_DE_ALCANCE
    }

    private final Motivo motivo;

    public AccesoUsuariosException(Motivo motivo, String mensaje) {
        super(mensaje);
        this.motivo = motivo;
    }

    public Motivo getMotivo() { return motivo; }
}
