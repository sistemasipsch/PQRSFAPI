-- ============================================================================
-- PLAZOS EN HORAS LABORALES O CORRIDAS: CADA PQRSF GUARDA LAS REGLAS CON LAS QUE SE RADICÓ
--
-- El backend crea estas columnas solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarlas o crearlas a mano; se puede ejecutar varias veces.
-- ============================================================================

ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS sla_plazo_horas BIGINT;
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS sla_umbral      DOUBLE PRECISION;
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS sla_jornada     VARCHAR(40); -- null = horas corridas
