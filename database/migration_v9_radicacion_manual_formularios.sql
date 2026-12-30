-- ============================================================================
-- RADICACIÓN MANUAL DE REINTEGROS Y ENCUESTAS: ORIGEN Y AUTORÍA
--
-- El backend crea estas columnas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
-- NULL en los registros anteriores: se muestran como WEB.
-- ============================================================================

ALTER TABLE reintegros             ADD COLUMN IF NOT EXISTS origen              VARCHAR(20);
ALTER TABLE reintegros             ADD COLUMN IF NOT EXISTS radicado_por        VARCHAR(150);
ALTER TABLE reintegros             ADD COLUMN IF NOT EXISTS radicado_por_nombre VARCHAR(120);
ALTER TABLE encuestas_satisfaccion ADD COLUMN IF NOT EXISTS origen              VARCHAR(20);
ALTER TABLE encuestas_satisfaccion ADD COLUMN IF NOT EXISTS radicado_por        VARCHAR(150);
ALTER TABLE encuestas_satisfaccion ADD COLUMN IF NOT EXISTS radicado_por_nombre VARCHAR(120);
