-- =====================================================================
-- v19: Configuración → Consecutivos: agregar, activar, desactivar y eliminar
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS modulo VARCHAR(20);   -- base de la numeración original del módulo; NULL = esta es la original
ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS activo BOOLEAN;       -- solo en las agregadas; si ninguna está activa se usa la original
