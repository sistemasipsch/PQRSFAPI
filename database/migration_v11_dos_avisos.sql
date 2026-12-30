-- ============================================================================
-- ALERTAS DEL SEMÁFORO: DOS AVISOS (10 HORAS AL ENCARGADO, 7 HORAS AL ENCARGADO Y AL JEFE)
--
-- El backend crea esta columna solo (spring.jpa.hibernate.ddl-auto=update).
-- Este script sirve para revisarla o crearla a mano; se puede ejecutar varias veces.
-- ============================================================================

ALTER TABLE alertas_sla ADD COLUMN IF NOT EXISTS aviso INTEGER;
