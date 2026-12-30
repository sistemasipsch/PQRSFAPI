-- ============================================================================
-- PQRSF: OBSERVACIONES, FIRMA Y C.C. DEL FORMATO PSIAU-FO-05
--
-- El backend crea estas columnas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
-- ============================================================================

ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS observaciones   TEXT;
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS firma           TEXT;
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS firma_documento VARCHAR(30);
