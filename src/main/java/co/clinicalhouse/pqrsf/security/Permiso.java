package co.clinicalhouse.pqrsf.security;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Funcionalidades del panel que se habilitan o quitan a cada rol desde Configuración → Permisos: una por cada acción.
 * El SUPER_ADMIN siempre tiene todas. Los permisos ligados a una sede ({@link #isPorSede()}) se dan para «sus sedes» (las del usuario)
 * o para «todas las sedes» (el mismo código con {@link #TODAS}).
 */
public enum Permiso {
    // Reportes
    GENERAL_REPORTES("Ver el resumen general", "Reportes"),
    SEDES_REPORTES("Ver el reporte por sede", "Reportes"),
    AREAS_REPORTES("Ver el reporte por área", "Reportes"),
    RESPONSABLES_REPORTES("Ver el reporte por responsable", "Reportes"),
    CONSOLIDADO_REPORTES("Descargar el consolidado general", "Reportes", "GENERAL_REPORTES"),
    RESUMEN_REPORTES("Descargar el resumen con gráficas", "Reportes", "GENERAL_REPORTES"),
    DETALLE_REPORTES("Descargar el detalle de SLA", "Reportes", "GENERAL_REPORTES"),
    REINTEGROS_REPORTES("Descargar los reintegros del periodo", "Reportes", "GENERAL_REPORTES"),

    // PQRSF
    LISTAR_PQRSF("Ver la bandeja", "PQRSF"),
    DETALLE_PQRSF("Abrir una solicitud y ver sus datos", "PQRSF", "LISTAR_PQRSF"),
    ADJUNTOS_PQRSF("Ver los adjuntos", "PQRSF", "DETALLE_PQRSF"),
    DESCARGAR_ADJUNTOS_PQRSF("Descargar los adjuntos", "PQRSF", "ADJUNTOS_PQRSF"),
    SOLUCION_PQRSF("Ver la solución", "PQRSF", "DETALLE_PQRSF"),
    TRAZA_PQRSF("Ver la trazabilidad", "PQRSF", "DETALLE_PQRSF"),
    RADICAR_PQRSF("Radicar PQRSF manualmente", "PQRSF"),
    EDITAR_DATOS_PQRSF("Completar o corregir los datos de una PQRSF", "PQRSF", "DETALLE_PQRSF"),
    RADICADO_PQRSF("Dejar en «Radicado»", "PQRSF", "LISTAR_PQRSF"),
    REVISADO_PQRSF("Pasar a «Revisado»", "PQRSF", "LISTAR_PQRSF"),
    PROCESO_PQRSF("Pasar a «En proceso»", "PQRSF", "LISTAR_PQRSF"),
    SOLUCIONADO_PQRSF("Marcar «Solucionado» (definitivo)", "PQRSF", "LISTAR_PQRSF"),
    RESPONSABLE_PQRSF("Asignar el responsable", "PQRSF", "LISTAR_PQRSF"),
    AREA_PQRSF("Cambiar el área", "PQRSF", "LISTAR_PQRSF"),
    SEDE_PQRSF("Cambiar la sede", "PQRSF", "LISTAR_PQRSF"),
    RESPONDER_CORREO("Responder por correo", "PQRSF", "LISTAR_PQRSF"),
    PDF_PQRSF("Descargar la PQRSF en PDF", "PQRSF", "DETALLE_PQRSF"),
    EXCEL_PQRSF("Descargar la PQRSF en Excel", "PQRSF", "DETALLE_PQRSF"),
    EXPORTAR_PQRSF("Exportar el consolidado de PQRSF", "PQRSF", "LISTAR_PQRSF"),

    // Radicadas por correo
    ESPERA_CORREOS("Ver la sala de espera", "Radicadas por correo", "LISTAR_PQRSF"),
    CANCELADAS_CORREOS("Ver las canceladas", "Radicadas por correo", "LISTAR_PQRSF"),
    IMPORTAR_CORREOS("Agregar un correo (si viene completo, se radica)", "Radicadas por correo", "ESPERA_CORREOS"),
    COMPLETAR_CORREOS("Completar o corregir los datos", "Radicadas por correo", "ESPERA_CORREOS"),
    RELEER_CORREOS("Volver a leer el correo", "Radicadas por correo", "ESPERA_CORREOS"),
    ACEPTAR_CORREOS("Aceptar y radicar", "Radicadas por correo", "ESPERA_CORREOS"),
    CANCELAR_CORREOS("Cancelar solicitudes", "Radicadas por correo", "ESPERA_CORREOS"),
    DEVOLVER_CORREOS("Devolver canceladas a la sala de espera", "Radicadas por correo", "CANCELADAS_CORREOS"),

    // Reintegros
    LISTAR_REINTEGROS("Ver la bandeja", "Reintegros"),
    DETALLE_REINTEGROS("Abrir una solicitud y ver sus datos", "Reintegros", "LISTAR_REINTEGROS"),
    ADJUNTOS_REINTEGROS("Ver los documentos", "Reintegros", "DETALLE_REINTEGROS"),
    DESCARGAR_ADJUNTOS_REINTEGROS("Descargar los documentos", "Reintegros", "ADJUNTOS_REINTEGROS"),
    SOLUCION_REINTEGROS("Ver la solución", "Reintegros", "DETALLE_REINTEGROS"),
    TRAZA_REINTEGROS("Ver la trazabilidad", "Reintegros", "DETALLE_REINTEGROS"),
    ESCRIBIR_REINTEGROS("Escribir al solicitante", "Reintegros", "LISTAR_REINTEGROS"),
    RADICAR_REINTEGROS("Radicar reintegros manualmente", "Reintegros"),
    RADICADO_REINTEGROS("Dejar en «Radicado»", "Reintegros", "LISTAR_REINTEGROS"),
    REVISADO_REINTEGROS("Pasar a «Revisado»", "Reintegros", "LISTAR_REINTEGROS"),
    PROCESO_REINTEGROS("Pasar a «En proceso»", "Reintegros", "LISTAR_REINTEGROS"),
    SOLUCIONADO_REINTEGROS("Marcar «Solucionado» (definitivo)", "Reintegros", "LISTAR_REINTEGROS"),
    RESPONSABLE_REINTEGROS("Asignar el responsable", "Reintegros", "LISTAR_REINTEGROS"),
    SEDE_REINTEGROS("Cambiar la sede", "Reintegros", "LISTAR_REINTEGROS"),
    PDF_REINTEGROS("Descargar el reintegro en PDF", "Reintegros", "DETALLE_REINTEGROS"),
    EXCEL_REINTEGROS("Descargar el reintegro en Excel", "Reintegros", "DETALLE_REINTEGROS"),
    EXPORTAR_REINTEGROS("Exportar el consolidado de reintegros", "Reintegros", "LISTAR_REINTEGROS"),

    // Tutelas y entes de control
    LISTAR_TUTELAS("Ver la bandeja", "Tutelas"),
    DETALLE_TUTELAS("Abrir una tutela y ver sus datos", "Tutelas", "LISTAR_TUTELAS"),
    ADJUNTOS_TUTELAS("Ver los documentos", "Tutelas", "DETALLE_TUTELAS"),
    DESCARGAR_ADJUNTOS_TUTELAS("Descargar los documentos", "Tutelas", "ADJUNTOS_TUTELAS"),
    SOLUCION_TUTELAS("Ver la solución", "Tutelas", "DETALLE_TUTELAS"),
    TRAZA_TUTELAS("Ver la trazabilidad", "Tutelas", "DETALLE_TUTELAS"),
    RADICAR_TUTELAS("Agregar tutelas: pegar o subir el correo y radicar manualmente", "Tutelas"),
    EDITAR_DATOS_TUTELAS("Completar o corregir los datos y el término", "Tutelas", "DETALLE_TUTELAS"),
    RADICADO_TUTELAS("Dejar en «Radicado»", "Tutelas", "LISTAR_TUTELAS"),
    REVISADO_TUTELAS("Pasar a «Revisado»", "Tutelas", "LISTAR_TUTELAS"),
    PROCESO_TUTELAS("Pasar a «En proceso»", "Tutelas", "LISTAR_TUTELAS"),
    SOLUCIONADO_TUTELAS("Responder y marcar «Solucionado» (definitivo)", "Tutelas", "LISTAR_TUTELAS"),
    RESPONSABLE_TUTELAS("Asignar el responsable", "Tutelas", "LISTAR_TUTELAS"),
    SEDE_TUTELAS("Cambiar la sede", "Tutelas", "LISTAR_TUTELAS"),
    PDF_TUTELAS("Descargar la tutela en PDF", "Tutelas", "DETALLE_TUTELAS"),
    EXCEL_TUTELAS("Descargar la tutela en Excel", "Tutelas", "DETALLE_TUTELAS"),
    EXPORTAR_TUTELAS("Exportar el consolidado de tutelas", "Tutelas", "LISTAR_TUTELAS"),
    ESPERA_TUTELAS("Ver la sala de espera y las canceladas", "Tutelas"),
    ACEPTAR_TUTELAS("Aceptar y radicar las que están en espera", "Tutelas", "ESPERA_TUTELAS"),
    CANCELAR_TUTELAS("Cancelar o devolver a la sala de espera", "Tutelas", "ESPERA_TUTELAS"),

    // Encuestas
    LISTAR_ENCUESTAS("Ver la lista de encuestas", "Encuestas"),
    DETALLE_ENCUESTAS("Abrir una encuesta y ver sus respuestas", "Encuestas", "LISTAR_ENCUESTAS"),
    RESULTADOS_ENCUESTAS("Ver los resultados por pregunta", "Encuestas", "LISTAR_ENCUESTAS"),
    REGISTRAR_ENCUESTAS("Registrar encuestas manualmente", "Encuestas"),
    EXPORTAR_ENCUESTAS("Exportar el consolidado de encuestas", "Encuestas", "LISTAR_ENCUESTAS"),

    // Encuesta de satisfacción de servicios (la del QR de las tarjetas)
    VER_SERVICIOS("Ver los reportes", "Satisfacción de servicios"),
    RESPUESTAS_SERVICIOS("Ver las respuestas con los datos del paciente", "Satisfacción de servicios", "VER_SERVICIOS"),
    EXPORTAR_SERVICIOS("Descargar el Excel dinámico y el PDF", "Satisfacción de servicios", "VER_SERVICIOS"),
    IMPORTAR_SERVICIOS("Subir el Excel de respuestas", "Satisfacción de servicios", "VER_SERVICIOS"),
    TARJETA_SERVICIOS("Generar la tarjeta con el código QR", "Satisfacción de servicios", "VER_SERVICIOS"),
    CONFIGURAR_TARJETA_SERVICIOS("Configurar la tarjeta: enlace y diseño", "Satisfacción de servicios"),

    // Modales
    // Solicitud interna: oficios a otras entidades
    LISTAR_INTERNAS("Ver las solicitudes internas", "Solicitud interna"),
    DETALLE_INTERNAS("Abrir una solicitud y ver su contenido", "Solicitud interna", "LISTAR_INTERNAS"),
    ADJUNTOS_INTERNAS("Ver los adjuntos", "Solicitud interna", "DETALLE_INTERNAS"),
    DESCARGAR_ADJUNTOS_INTERNAS("Descargar los adjuntos", "Solicitud interna", "ADJUNTOS_INTERNAS"),
    CREAR_INTERNAS("Crear y enviar solicitudes", "Solicitud interna", "LISTAR_INTERNAS"),
    REGISTRO_INTERNAS("Ver también los consecutivos de las respuestas", "Solicitud interna", "LISTAR_INTERNAS"),
    EXPORTAR_INTERNAS("Exportar el consolidado", "Solicitud interna", "LISTAR_INTERNAS"),
    VER_MODALES("Ver los modales", "Modales"),
    CREAR_MODALES("Subir modales", "Modales", "VER_MODALES"),
    EDITAR_MODALES("Editar modales", "Modales", "VER_MODALES"),
    ACTIVAR_MODALES("Habilitar modales", "Modales", "VER_MODALES"),
    DESACTIVAR_MODALES("Inhabilitar modales", "Modales", "VER_MODALES"),
    ELIMINAR_MODALES("Eliminar modales", "Modales", "VER_MODALES"),

    // Usuarios
    VER_USUARIOS("Ver usuarios", "Usuarios"),
    CREAR_USUARIOS("Crear usuarios", "Usuarios", "VER_USUARIOS"),
    EDITAR_USUARIOS("Editar usuarios", "Usuarios", "VER_USUARIOS"),
    ACTIVAR_USUARIOS("Activar usuarios", "Usuarios", "VER_USUARIOS"),
    DESACTIVAR_USUARIOS("Desactivar usuarios", "Usuarios", "VER_USUARIOS"),
    CLAVE_USUARIOS("Cambiar la contraseña de otros usuarios", "Usuarios", "VER_USUARIOS"),
    ELIMINAR_USUARIOS("Eliminar usuarios", "Usuarios", "VER_USUARIOS"),

    // Consecutivos
    VER_CONSECUTIVOS("Ver consecutivos", "Consecutivos"),
    CREAR_CONSECUTIVOS("Crear consecutivos", "Consecutivos", "VER_CONSECUTIVOS"),
    EDITAR_CONSECUTIVOS("Editar consecutivos", "Consecutivos", "VER_CONSECUTIVOS"),
    ACTIVAR_CONSECUTIVOS("Activar consecutivos", "Consecutivos", "VER_CONSECUTIVOS"),
    DESACTIVAR_CONSECUTIVOS("Desactivar consecutivos", "Consecutivos", "VER_CONSECUTIVOS"),
    PRINCIPAL_CONSECUTIVOS("Elegir el consecutivo principal", "Consecutivos", "VER_CONSECUTIVOS"),
    ELIMINAR_CONSECUTIVOS("Eliminar consecutivos", "Consecutivos", "VER_CONSECUTIVOS"),

    // Sedes
    VER_SEDES("Ver sedes", "Sedes"),
    CREAR_SEDES("Crear sedes", "Sedes", "VER_SEDES"),
    EDITAR_SEDES("Editar sedes", "Sedes", "VER_SEDES"),
    ACTIVAR_SEDES("Activar sedes", "Sedes", "VER_SEDES"),
    DESACTIVAR_SEDES("Desactivar sedes", "Sedes", "VER_SEDES"),
    ELIMINAR_SEDES("Eliminar sedes", "Sedes", "VER_SEDES"),

    // Áreas
    VER_AREAS("Ver áreas", "Áreas"),
    CREAR_AREAS("Crear áreas", "Áreas", "VER_AREAS"),
    EDITAR_AREAS("Editar áreas", "Áreas", "VER_AREAS"),
    ACTIVAR_AREAS("Activar áreas", "Áreas", "VER_AREAS"),
    DESACTIVAR_AREAS("Desactivar áreas", "Áreas", "VER_AREAS"),
    ELIMINAR_AREAS("Eliminar áreas", "Áreas", "VER_AREAS"),

    // Cargos
    VER_CARGOS("Ver cargos", "Cargos"),
    CREAR_CARGOS("Crear cargos", "Cargos", "VER_CARGOS"),
    EDITAR_CARGOS("Editar cargos", "Cargos", "VER_CARGOS"),
    ACTIVAR_CARGOS("Activar cargos", "Cargos", "VER_CARGOS"),
    DESACTIVAR_CARGOS("Desactivar cargos", "Cargos", "VER_CARGOS"),
    ELIMINAR_CARGOS("Eliminar cargos", "Cargos", "VER_CARGOS"),

    // Tipos de tutela
    VER_TIPOS_TUTELA("Ver los tipos de tutela", "Tipos de tutela"),
    CREAR_TIPOS_TUTELA("Crear tipos de tutela", "Tipos de tutela", "VER_TIPOS_TUTELA"),
    EDITAR_TIPOS_TUTELA("Editar tipos de tutela", "Tipos de tutela", "VER_TIPOS_TUTELA"),
    ACTIVAR_TIPOS_TUTELA("Activar tipos de tutela", "Tipos de tutela", "VER_TIPOS_TUTELA"),
    DESACTIVAR_TIPOS_TUTELA("Desactivar tipos de tutela", "Tipos de tutela", "VER_TIPOS_TUTELA"),
    ELIMINAR_TIPOS_TUTELA("Eliminar tipos de tutela", "Tipos de tutela", "VER_TIPOS_TUTELA"),

    // Roles
    VER_ROLES("Ver roles", "Roles"),
    CREAR_ROLES("Crear roles", "Roles", "VER_ROLES"),
    EDITAR_ROLES("Editar roles", "Roles", "VER_ROLES"),
    ACTIVAR_ROLES("Activar roles", "Roles", "VER_ROLES"),
    DESACTIVAR_ROLES("Desactivar roles", "Roles", "VER_ROLES"),
    ELIMINAR_ROLES("Eliminar roles", "Roles", "VER_ROLES"),

    // Permisos
    VER_PERMISOS("Ver los permisos de cada rol", "Permisos"),
    EDITAR_PERMISOS("Cambiar los permisos de los roles (solo los que él mismo tiene)", "Permisos", "VER_PERMISOS"),

    // Alertas
    VER_ALERTAS("Ver el estado de las alertas", "Alertas"),
    PROBAR_ALERTAS("Enviar correos de prueba", "Alertas", "VER_ALERTAS"),

    // Sistema
    /** Anterior: un solo alcance para todo. Al arrancar pasa a cada permiso por sede; ya no se muestra ni se asigna. */
    VER_TODAS_SEDES("Ver las solicitudes de todas las sedes", "Sistema"),
    VER_TIEMPOS("Ver los tiempos de respuesta", "Sistema"),
    EDITAR_TIEMPOS("Cambiar los tiempos de respuesta", "Sistema", "VER_TIEMPOS"),
    VER_AUDITORIA("Ver la auditoría", "Sistema");

    private final String descripcion;
    private final String grupo;
    private final String requiere;

    Permiso(String descripcion, String grupo) {
        this(descripcion, grupo, null);
    }

    Permiso(String descripcion, String grupo, String requiere) {
        this.descripcion = descripcion;
        this.grupo = grupo;
        this.requiere = requiere;
    }

    public String getDescripcion() { return descripcion; }
    public String getGrupo() { return grupo; }

    /** Sufijo del código cuando el permiso vale en todas las sedes: VER_MODALES:TODAS. Sin él, solo en las sedes del usuario. */
    public static final String TODAS = ":TODAS";

    private static final Set<String> GRUPOS_POR_SEDE =
            Set.of("Reportes", "PQRSF", "Reintegros", "Tutelas", "Encuestas", "Satisfacción de servicios", "Solicitud interna",
                    "Modales", "Usuarios", "Áreas", "Sedes");

    /** ¿Lo que maneja pertenece a una sede? Una sede nueva todavía no es de nadie, y el Excel y la tarjeta de servicios son de toda la IPS. */
    public boolean isPorSede() {
        return switch (this) {
            case CREAR_SEDES, IMPORTAR_SERVICIOS, TARJETA_SERVICIOS, CONFIGURAR_TARJETA_SERVICIOS -> false;
            default -> GRUPOS_POR_SEDE.contains(grupo);
        };
    }

    /** Permiso para dejar una solicitud en ese estado. {@code modulo}: PQRSF, REINTEGROS o TUTELAS. */
    public static Permiso deEstado(String estado, String modulo) {
        String e = estado == null ? "" : estado.trim().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        String accion = switch (e) {
            case "radicado" -> "RADICADO";
            case "revisado" -> "REVISADO";
            case "en proceso" -> "PROCESO";
            case "solucionado" -> "SOLUCIONADO";
            default -> throw new IllegalArgumentException("Estado no reconocido: " + estado);
        };
        return valueOf(accion + "_" + modulo);
    }

    public String enTodas() { return name() + TODAS; }

    /** Permiso sin el que este no sirve en el panel (p. ej. ver la lista antes de editarla); null si no depende de otro. */
    public String getRequiere() { return requiere; }

    /**
     * Permisos que antes agrupaban varias acciones → los de ahora. Al arrancar se reemplazan en los roles
     * ({@link PermisoService#inicializar()}), para que nadie gane ni pierda nada.
     */
    static final Map<String, Set<Permiso>> ANTERIORES = Map.ofEntries(
            Map.entry("EXPORTAR_REPORTES", EnumSet.of(CONSOLIDADO_REPORTES, RESUMEN_REPORTES, DETALLE_REPORTES, REINTEGROS_REPORTES, EXPORTAR_PQRSF, EXPORTAR_REINTEGROS)),
            Map.entry("RADICAR_MANUAL", EnumSet.of(RADICAR_PQRSF, RADICAR_REINTEGROS, REGISTRAR_ENCUESTAS, EDITAR_DATOS_PQRSF, ESPERA_CORREOS, CANCELADAS_CORREOS,
                    IMPORTAR_CORREOS, COMPLETAR_CORREOS, RELEER_CORREOS, ACEPTAR_CORREOS, CANCELAR_CORREOS, DEVOLVER_CORREOS)),
            Map.entry("ASIGNAR_RESPONSABLE", EnumSet.of(RESPONSABLE_PQRSF, AREA_PQRSF, SEDE_PQRSF)),
            Map.entry("VER_REINTEGROS", EnumSet.of(LISTAR_REINTEGROS, DETALLE_REINTEGROS, ADJUNTOS_REINTEGROS, DESCARGAR_ADJUNTOS_REINTEGROS, SOLUCION_REINTEGROS, TRAZA_REINTEGROS, ESCRIBIR_REINTEGROS, PDF_REINTEGROS, EXCEL_REINTEGROS)),
            Map.entry("GESTIONAR_REINTEGROS", EnumSet.of(RADICADO_REINTEGROS, REVISADO_REINTEGROS, PROCESO_REINTEGROS, SOLUCIONADO_REINTEGROS, RESPONSABLE_REINTEGROS, SEDE_REINTEGROS)),
            Map.entry("VER_ENCUESTAS", EnumSet.of(LISTAR_ENCUESTAS, DETALLE_ENCUESTAS, RESULTADOS_ENCUESTAS, EXPORTAR_ENCUESTAS)),
            Map.entry("GESTIONAR_MODALES", EnumSet.of(VER_MODALES, CREAR_MODALES, EDITAR_MODALES, ACTIVAR_MODALES, DESACTIVAR_MODALES, ELIMINAR_MODALES)),
            Map.entry("GESTIONAR_USUARIOS_SEDE", EnumSet.of(VER_USUARIOS, CREAR_USUARIOS, EDITAR_USUARIOS, ACTIVAR_USUARIOS, DESACTIVAR_USUARIOS, CLAVE_USUARIOS)),
            Map.entry("IMPRIMIR_PQRSF", EnumSet.of(PDF_PQRSF, EXCEL_PQRSF)),
            Map.entry("IMPRIMIR_REINTEGROS", EnumSet.of(PDF_REINTEGROS, EXCEL_REINTEGROS)),
            Map.entry("EDITAR_CORREOS", EnumSet.of(COMPLETAR_CORREOS, RELEER_CORREOS)),
            Map.entry("ESTADO_MODALES", EnumSet.of(ACTIVAR_MODALES, DESACTIVAR_MODALES)),
            Map.entry("ESTADO_USUARIOS", EnumSet.of(ACTIVAR_USUARIOS, DESACTIVAR_USUARIOS)),
            Map.entry("ESTADO_CONSECUTIVOS", EnumSet.of(ACTIVAR_CONSECUTIVOS, DESACTIVAR_CONSECUTIVOS, PRINCIPAL_CONSECUTIVOS)),
            Map.entry("ESTADO_SEDES", EnumSet.of(ACTIVAR_SEDES, DESACTIVAR_SEDES)),
            Map.entry("ESTADO_AREAS", EnumSet.of(ACTIVAR_AREAS, DESACTIVAR_AREAS)),
            Map.entry("ESTADO_CARGOS", EnumSet.of(ACTIVAR_CARGOS, DESACTIVAR_CARGOS)),
            Map.entry("ESTADO_ROLES", EnumSet.of(ACTIVAR_ROLES, DESACTIVAR_ROLES)),
            Map.entry("VER_REPORTES", EnumSet.of(GENERAL_REPORTES, SEDES_REPORTES, AREAS_REPORTES, RESPONSABLES_REPORTES)),
            Map.entry("DESCARGAR_REPORTES", EnumSet.of(CONSOLIDADO_REPORTES, RESUMEN_REPORTES, DETALLE_REPORTES, REINTEGROS_REPORTES)),
            Map.entry("VER_PQRSF", EnumSet.of(LISTAR_PQRSF, DETALLE_PQRSF, ADJUNTOS_PQRSF, DESCARGAR_ADJUNTOS_PQRSF, SOLUCION_PQRSF, TRAZA_PQRSF)),
            Map.entry("CAMBIAR_ESTADO", EnumSet.of(RADICADO_PQRSF, REVISADO_PQRSF, PROCESO_PQRSF, SOLUCIONADO_PQRSF)),
            Map.entry("VER_CORREOS", EnumSet.of(ESPERA_CORREOS, CANCELADAS_CORREOS)),
            Map.entry("BANDEJA_REINTEGROS", EnumSet.of(LISTAR_REINTEGROS, DETALLE_REINTEGROS, ADJUNTOS_REINTEGROS, DESCARGAR_ADJUNTOS_REINTEGROS, SOLUCION_REINTEGROS, TRAZA_REINTEGROS, ESCRIBIR_REINTEGROS)),
            Map.entry("ESTADO_REINTEGROS", EnumSet.of(RADICADO_REINTEGROS, REVISADO_REINTEGROS, PROCESO_REINTEGROS, SOLUCIONADO_REINTEGROS)),
            Map.entry("BANDEJA_ENCUESTAS", EnumSet.of(LISTAR_ENCUESTAS, DETALLE_ENCUESTAS, RESULTADOS_ENCUESTAS)),
            Map.entry("CONFIGURAR_TIEMPOS", EnumSet.of(VER_TIEMPOS, EDITAR_TIEMPOS)));

    /** Lo que solo tiene el Super Administrador mientras no se lo dé a un rol. */
    private static final Set<String> GRUPOS_ADMINISTRACION =
            Set.of("Usuarios", "Consecutivos", "Sedes", "Áreas", "Cargos", "Tipos de tutela", "Roles", "Permisos", "Alertas");

    /** Permisos con los que arranca cada rol la primera vez. */
    public static Set<Permiso> predeterminados(String rol) {
        if ("JEFE_SIAU".equals(rol)) {
            Set<Permiso> jefe = EnumSet.allOf(Permiso.class);
            jefe.removeIf(p -> GRUPOS_ADMINISTRACION.contains(p.grupo));
            return jefe;
        }
        if ("FUNCIONARIO_SIAU".equals(rol)) {
            return EnumSet.of(GENERAL_REPORTES, SEDES_REPORTES, AREAS_REPORTES, RESPONSABLES_REPORTES, LISTAR_PQRSF, DETALLE_PQRSF,
                    ADJUNTOS_PQRSF, DESCARGAR_ADJUNTOS_PQRSF, SOLUCION_PQRSF, TRAZA_PQRSF, RADICADO_PQRSF, REVISADO_PQRSF, PROCESO_PQRSF,
                    SOLUCIONADO_PQRSF, RESPONDER_CORREO, PDF_PQRSF, EXCEL_PQRSF, LISTAR_REINTEGROS, DETALLE_REINTEGROS,
                    ADJUNTOS_REINTEGROS, DESCARGAR_ADJUNTOS_REINTEGROS, SOLUCION_REINTEGROS, TRAZA_REINTEGROS, ESCRIBIR_REINTEGROS, PDF_REINTEGROS, EXCEL_REINTEGROS,
                    RADICADO_REINTEGROS, REVISADO_REINTEGROS, PROCESO_REINTEGROS, SOLUCIONADO_REINTEGROS, RESPONSABLE_REINTEGROS, SEDE_REINTEGROS,
                    LISTAR_ENCUESTAS, DETALLE_ENCUESTAS, RESULTADOS_ENCUESTAS, EXPORTAR_ENCUESTAS);
        }
        return EnumSet.noneOf(Permiso.class);
    }
}
