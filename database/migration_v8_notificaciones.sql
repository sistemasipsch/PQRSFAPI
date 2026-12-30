-- ============================================================================
-- CAMPANILLA DEL PANEL
--
-- El backend crea esta columna solo (spring.jpa.hibernate.ddl-auto=update); se puede ejecutar varias veces.
-- Guarda cuándo abrió cada usuario la campanilla: lo posterior se muestra como no leído.
-- ============================================================================

ALTER TABLE usuarios ADD COLUMN IF NOT EXISTS notificaciones_vistas_el TIMESTAMP;
