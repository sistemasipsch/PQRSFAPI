-- =====================================================================
-- v22: cada permiso vale en las sedes del usuario o en todas, y los modales pueden ser de una sede
-- El servidor lo aplica solo al iniciar; este archivo es la referencia.
-- =====================================================================

ALTER TABLE modales ADD COLUMN IF NOT EXISTS sede VARCHAR(120);   -- null = general (todas las sedes)

-- permisos_rol:
--  * Los permisos que juntaban dos acciones se separan en los mismos roles (activar / desactivar, PDF / Excel,
--    completar / volver a leer; ver la bandeja / abrir / adjuntos / trazabilidad; cada estado; cada parte de Reportes). Equivalencias en Permiso.ANTERIORES.
--  * «X:TODAS» = el rol tiene el permiso X en todas las sedes. Sin esa fila, X vale solo en las sedes del usuario.
--  * VER_TODAS_SEDES desaparece: los roles que lo tenían quedan con «:TODAS» en sus permisos por sede
--    (PermisoService.separarAlcance). Los de Usuarios siguen siendo solo de sus sedes.
