package co.clinicalhouse.pqrsf.security;

import java.util.EnumSet;
import java.util.Set;

/**
 * Funcionalidades del panel que se pueden habilitar o quitar por rol desde Configuración → Permisos.
 * El SUPER_ADMIN siempre tiene todas; Áreas, Cargos y Permisos son exclusivas del SUPER_ADMIN.
 * El módulo de Usuarios es del SUPER_ADMIN y, limitado a sus sedes, de quien tenga GESTIONAR_USUARIOS_SEDE.
 */
public enum Permiso {
    VER_REPORTES("Ver reportes y SLA", "Reportes"),
    EXPORTAR_REPORTES("Exportar reportes (CSV)", "Reportes"),
    VER_PQRSF("Ver la bandeja de PQRSF", "PQRSF"),
    CAMBIAR_ESTADO("Cambiar el estado de una PQRSF", "PQRSF"),
    ASIGNAR_RESPONSABLE("Asignar responsable y área", "PQRSF"),
    RESPONDER_CORREO("Responder por correo", "PQRSF"),
    IMPRIMIR_PQRSF("Imprimir / PDF de la PQRSF", "PQRSF"),
    VER_REINTEGROS("Ver la bandeja de solicitudes de reintegro", "Reintegros"),
    GESTIONAR_REINTEGROS("Cambiar estado y asignar responsable de reintegros", "Reintegros"),
    VER_ENCUESTAS("Ver las encuestas de satisfacción y sus resultados", "Encuestas"),
    GESTIONAR_MODALES("Subir, habilitar, inhabilitar y eliminar los modales de los formularios", "Modales"),
    VER_TODAS_SEDES("Ver las solicitudes de todas las sedes (no solo las suyas)", "Sedes"),
    GESTIONAR_USUARIOS_SEDE("Crear y administrar los usuarios de sus sedes (coordinadores de sede)", "Usuarios"),
    VER_AUDITORIA("Ver la auditoría", "Sistema"),
    CONFIGURAR_TIEMPOS("Configurar tiempos de respuesta", "Sistema");

    private final String descripcion;
    private final String grupo;

    Permiso(String descripcion, String grupo) {
        this.descripcion = descripcion;
        this.grupo = grupo;
    }

    public String getDescripcion() { return descripcion; }
    public String getGrupo() { return grupo; }

    /** Roles cuyas funcionalidades se configuran (el SUPER_ADMIN no se configura: tiene todo). */
    public static final String[] ROLES_CONFIGURABLES = {"JEFE_SIAU", "FUNCIONARIO_SIAU"};

    /** Permisos con los que arranca cada rol la primera vez. */
    public static Set<Permiso> predeterminados(String rol) {
        // GESTIONAR_USUARIOS_SEDE nunca viene por defecto: lo otorga el Super Admin en Configuración → Permisos
        if ("JEFE_SIAU".equals(rol)) return EnumSet.complementOf(EnumSet.of(GESTIONAR_USUARIOS_SEDE));
        if ("FUNCIONARIO_SIAU".equals(rol)) {
            return EnumSet.of(VER_REPORTES, VER_PQRSF, CAMBIAR_ESTADO, RESPONDER_CORREO, IMPRIMIR_PQRSF,
                    VER_REINTEGROS, GESTIONAR_REINTEGROS, VER_ENCUESTAS);
        }
        return EnumSet.noneOf(Permiso.class);
    }
}
