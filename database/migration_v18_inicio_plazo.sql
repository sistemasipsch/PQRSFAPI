-- =====================================================================
-- v18: el plazo de las PQRSF que llegan por correo corre desde la fecha del correo, no desde que se aceptan en la sala de espera
-- Hibernate (ddl-auto=update) lo aplica solo al iniciar el servidor; este archivo es la referencia.
-- =====================================================================

-- NULL = el plazo corre desde fecha_radicacion
ALTER TABLE pqrsf ADD COLUMN IF NOT EXISTS inicio_plazo TIMESTAMP;

-- OPCIONAL, no se aplica solo: la misma regla para las que ya se habían radicado. Puede dejar vencidas algunas que hoy no lo están
-- y hacer que salgan sus avisos por correo.
-- UPDATE pqrsf p SET inicio_plazo = s.recibido_el
--   FROM solicitudes_correo s
--  WHERE s.consecutivo = p.consecutivo AND s.recibido_el < p.fecha_radicacion AND p.inicio_plazo IS NULL;
