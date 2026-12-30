-- =====================================================================
-- v16: Configuración → Consecutivos (prefijo y próximo número de cada módulo)
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS prefijo VARCHAR(20);   -- NULL = el de siempre (base)
ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS desde INTEGER;         -- número desde el que se sigue en desde_anio
ALTER TABLE series_consecutivo ADD COLUMN IF NOT EXISTS desde_anio INTEGER;    -- los demás años arrancan en 1
