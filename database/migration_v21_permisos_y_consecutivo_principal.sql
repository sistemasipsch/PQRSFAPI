-- =====================================================================
-- v21: varios consecutivos activos por módulo (uno es el principal) y un permiso por cada acción
-- El servidor lo aplica solo al iniciar; este archivo es la referencia.
-- =====================================================================

ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS principal BOOLEAN;   -- el que usan la web y el correo; si ninguno lo es, el original

-- permisos_rol: los permisos que agrupaban varias acciones se reemplazan por uno por acción, en los mismos roles
-- (PermisoService.separarPermisosAnteriores; equivalencias en Permiso.ANTERIORES).
